"""Rebuild twice, inspect, and compile/run extracted sources."""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import tempfile
from zipfile import ZipFile

from package_candidate import FILES, build


def cli(root, *args):
    return subprocess.check_output(["java", "-jar", "app.jar", *args], cwd=root)


with tempfile.TemporaryDirectory() as folder:
    root = Path(folder)
    a, b = root / "a.zip", root / "b.zip"
    sha = build(a)
    assert build(b) == sha and a.read_bytes() == b.read_bytes()
    try:
        build(a)
    except FileExistsError:
        pass
    else:
        raise AssertionError("candidate overwrote existing destination")
    clean = root / "clean"
    with ZipFile(a) as archive:
        assert archive.testzip() is None
        assert set(archive.namelist()) == set(FILES) | {"MANIFEST.json"}
        manifest = json.loads(archive.read("MANIFEST.json"))
        assert set(manifest["sha256"]) == set(FILES)
        for name, digest in manifest["sha256"].items():
            assert hashlib.sha256(archive.read(name)).hexdigest() == digest
        archive.extractall(clean)
    subprocess.run([os.environ.get("KOTLINC", "kotlinc"), "Main.kt", "TravelLedger.kt",
                    "TravelLedgerTests.kt", "-include-runtime", "-d", "app.jar"], cwd=clean, check=True)
    assert b"cen" in cli(clean, "--self-test")
    legacy = clean / "examples/despesas.tsv"
    before = legacy.read_bytes()
    assert len(cli(clean, "Ana,Bia,Caio", "examples/despesas.tsv").splitlines()) == 2
    assert legacy.read_bytes() == before
    demo = clean / "demo.tsv"
    data = demo.write_bytes(cli(clean, "--ledger-demo-tsv"))
    before = demo.read_bytes()
    assert cli(clean, "--ledger-report", "demo.tsv", "--totais").splitlines() == [
        b"despesas\ttotal_centavos", b"2\t19550"]
    assert demo.read_bytes() == before and len(before) == data
    print(f"Candidato ZIP 2x: {a.stat().st_size} bytes SHA256 {sha}")
    print("Manifesto, compilação offline e CLI extraída: OK")
