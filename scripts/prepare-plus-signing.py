"""Decode the owner-provided signing bundle without ever printing it."""
import base64
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys


def load_bundle(raw: str) -> tuple[bytes, str, str]:
    b = json.loads(raw)
    if not isinstance(b, dict) or set(b) != {"pkcs12", "password", "certificateSha256"}:
        raise ValueError("Invalid signing bundle schema")
    password, fingerprint = b["password"], b["certificateSha256"]
    if not isinstance(password, str) or not re.fullmatch(r"[a-zA-Z0-9_-]{20,128}", password):
        raise ValueError("Invalid signing password")
    if not isinstance(fingerprint, str) or not re.fullmatch(r"[0-9a-fA-F]{64}", fingerprint):
        raise ValueError("Invalid certificate fingerprint")
    pfx = base64.b64decode(b["pkcs12"], validate=True)
    if not 100 <= len(pfx) <= 32000:
        raise ValueError("Invalid PKCS#12 size")
    return pfx, password, fingerprint.lower()


def main() -> None:
    raw = os.environ.get("PLUS_ANDROID_SIGNING", "")
    output = Path(os.environ["GITHUB_OUTPUT"])
    if not raw:
        print("::warning::PLUS_ANDROID_SIGNING is not configured. This APK uses a temporary key and cannot reliably update an installation.")
        with output.open("a") as out:
            out.write("mode=ephemeral-key\n")
        return
    pfx, password, expected = load_bundle(raw)
    os.umask(0o077)
    temp = Path(os.environ["RUNNER_TEMP"])
    source, target = temp / "plus-source.p12", temp / "plus-signing.p12"
    source.write_bytes(pfx)
    env = dict(os.environ, PLUS_STORE_PASSWORD=password)
    common = ["keytool", "-J-Duser.language=en", "-J-Duser.country=US"]
    listing = subprocess.run(common + ["-list", "-v", "-storetype", "PKCS12", "-keystore", str(source),
        "-storepass:env", "PLUS_STORE_PASSWORD"], env=env, capture_output=True, text=True, check=True).stdout
    aliases = re.findall(r"^Alias name: (.+)$", listing, re.MULTILINE)
    if len(aliases) != 1 or "Entry type: PrivateKeyEntry" not in listing:
        raise ValueError("Signing bundle must contain exactly one private key")
    subprocess.run(common + ["-importkeystore", "-noprompt", "-srckeystore", str(source), "-srcstoretype", "PKCS12",
        "-srcstorepass:env", "PLUS_STORE_PASSWORD", "-srcalias", aliases[0], "-destkeystore", str(target),
        "-deststoretype", "PKCS12", "-deststorepass:env", "PLUS_STORE_PASSWORD", "-destkeypass:env", "PLUS_STORE_PASSWORD",
        "-destalias", "limusic-plus"], env=env, capture_output=True, check=True)
    cert = subprocess.run(common + ["-exportcert", "-keystore", str(target), "-storetype", "PKCS12", "-alias", "limusic-plus",
        "-storepass:env", "PLUS_STORE_PASSWORD"], env=env, capture_output=True, check=True).stdout
    if hashlib.sha256(cert).hexdigest() != expected:
        raise ValueError("Certificate fingerprint does not match bundle")
    props = temp / "plus-signing.properties"
    props.write_text(f"storeFile={target}\nstorePassword={password}\nkeyAlias=limusic-plus\nkeyPassword={password}\n")
    with Path("local.properties").open("a") as local:
        local.write(f"limusic.signing={props}\n")
    with Path(os.environ["GITHUB_ENV"]).open("a") as out:
        out.write(f"PLUS_CERT_SHA256={expected}\n")
    with output.open("a") as out:
        out.write("mode=stable-key\n")
    source.unlink()
    print("Persistent Limusic Plus signing certificate SHA-256:", expected)


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        print("::error::Persistent signing configuration failed (" + type(error).__name__ + "). Check the PLUS_ANDROID_SIGNING secret.", file=sys.stderr)
        sys.exit(1)
