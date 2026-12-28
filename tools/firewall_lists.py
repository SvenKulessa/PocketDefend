"""Reproduce the reviewed offline snapshot from a local ShadowWhisperer/BlockLists checkout."""
import gzip
import hashlib
import pathlib
import re
import sys

REVISION = "3bfcbd4c573f3f1703b296d1ccb3b321cb23d0bf"
PINS = {
    "Malware": "a4ccb958b6b1eb35f5fda0b7c7ee8bec765c35dc75cc03c01cb26f8e6cf5a13c",
    "Scam": "472672dd8efbbe5d1797526fac82ecf8921c51211fcd1a0ca57e38c764da4e9a",
    "Tracking": "6b99c8ef41afcfe919fc26bddfb25cf1cd897f4968b1f9f88f40018b771dbd3e",
    "Risk": "636ab71c5faede8738b6fb35d2f6b189d6d2335922a095e06715704d94574700",
}
LICENSE = "6b0382b16279f26ff69014300541967a356a666eb0b91b422f6862f6b7dad17e"
LABEL = re.compile(r"[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")
ROOT = pathlib.Path(__file__).resolve().parents[1] / "app/src/main/assets"


def verified(path, digest):
    data = path.read_bytes()
    if hashlib.sha256(data).hexdigest() != digest:
        raise ValueError(f"Unreviewed source: {path.name}")
    return data


def prepare(source):
    notice = verified(source / "LICENSE", LICENSE)
    inputs = {key: verified(source / "RAW" / key, pin) for key, pin in PINS.items()}
    for name, raw in inputs.items():
        fields = {line.strip().lower() for line in raw.decode().splitlines()}
        hosts = sorted(host for host in fields if 3 <= len(host) <= 253 and "." in host
                       and not host.split(".")[-1].isdigit()
                       and all(LABEL.fullmatch(label) for label in host.split(".")))
        if not 100 <= len(hosts) <= 150000:
            raise ValueError("Unexpected list size")
        plain = ("\n".join(hosts) + "\n").encode("ascii")
        (ROOT / "firewall" / (name + ".gz")).write_bytes(gzip.compress(plain, mtime=0))
        print(name, len(hosts), hashlib.sha256(plain).hexdigest())
    (ROOT / "licenses/blocklists.txt").write_bytes(
        (f"ShadowWhisperer/BlockLists • RAW • 11.12.2026\nhttps://github.com/ShadowWhisperer/"
         f"BlockLists/tree/{REVISION}\nMalware, Scam, Tracking, Risk\n"
         "Normalized, exact domain names only. See tools/firewall_lists.py.\n\n").encode() + notice)


if __name__ == "__main__":
    prepare(pathlib.Path(sys.argv[1]))
