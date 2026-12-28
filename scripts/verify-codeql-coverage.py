"""Reconcile actual CodeQL extraction notifications with exact tracked Kotlin files."""
import json
import os
import posixpath
import re
import subprocess
import sys
from pathlib import Path
from urllib.parse import unquote, urljoin, urlsplit

EXTRACTED = "java/diagnostics/successfully-extracted-files"

def relative_path(run, artifact, root):
    if not isinstance(artifact, dict):
        return None
    if type(artifact.get("index")) is int:
        index = artifact["index"]
        items = run.get("artifacts", [])
        if not 0 <= index < len(items):
            return None
        artifact = {**items[index].get("location", {}), **artifact}
    uri = artifact.get("uri")
    if not isinstance(uri, str):
        return None
    base_id = artifact.get("uriBaseId")
    seen = set()
    while base_id:
        if base_id in seen:
            return None
        seen.add(base_id)
        base = run.get("originalUriBaseIds", {}).get(base_id)
        if base_id == "%SRCROOT%" and not base:
            uri = urljoin("file://" + root.rstrip("/") + "/", uri)
            break
        if not isinstance(base, dict) or not isinstance(base.get("uri"), str):
            return None
        uri = urljoin(base["uri"], uri)
        base_id = base.get("uriBaseId")
    parsed = urlsplit(uri)
    if parsed.scheme not in ("", "file") or parsed.netloc not in ("", "localhost") or parsed.query or parsed.fragment:
        return None
    path = unquote(parsed.path)
    if not path or "\x00" in path:
        return None
    path = posixpath.normpath(posixpath.join(root, path))
    return path[len(root.rstrip("/") + "/"):] if path.startswith(root.rstrip("/") + "/") else None

def reconcile(data, root, tracked):
    if not tracked or not data.get("runs"):
        raise ValueError("Missing Kotlin inventory or real analysis")
    extracted = set()
    for run in data["runs"]:
        for invocation in run.get("invocations", []):
            if invocation.get("executionSuccessful") is False:
                raise ValueError("CodeQL analysis unsuccessful")
            for note in invocation.get("toolExecutionNotifications", []):
                if note.get("descriptor", {}).get("id") != EXTRACTED:
                    continue
                for loc in note.get("locations", []):
                    path = relative_path(run, loc.get("physicalLocation", {}).get("artifactLocation"), root)
                    if path is not None and path.endswith(".kt"):
                        extracted.add(path)
    return {
        "tracked_count": len(tracked),
        "tracked_extracted_count": len(tracked & extracted),
        "missing_count": len(tracked - extracted),
        "tracked_coverage_verified": tracked <= extracted,
        "coverage_basis": "SHA_BOUND_GIT_TRACKED",
    }

def main():
    if len(sys.argv) != 3 or not re.fullmatch(r"[a-f0-9]{40}", sys.argv[2]):
        return 2
    root = os.environ["GITHUB_WORKSPACE"].rstrip("/")
    sha = sys.argv[2]
    actual = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=root).decode().strip()
    if sha != actual:
        raise ValueError("Checkout SHA mismatch")
    subprocess.run(["git", "diff", "--quiet", "HEAD", "--", "*.kt"], cwd=root, check=True)
    paths = subprocess.check_output(["git", "ls-tree", "-r", "--name-only", "-z", sha], cwd=root).decode().split("\0")
    tracked = {p for p in paths if p.endswith(".kt")}
    result = reconcile(json.loads(Path(sys.argv[1]).read_text()), root, tracked)
    result["tracked_revision"] = sha
    print("POCKETDEFEND_KOTLIN_EXTRACTION", json.dumps(result, sort_keys=True))
    return 0 if result["tracked_coverage_verified"] else 2

if __name__ == "__main__":
    raise SystemExit(main())
