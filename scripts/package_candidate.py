"""Build a reproducible internal source candidate (not licensed for redistribution)."""
import argparse
import hashlib
import json
from pathlib import Path
from zipfile import ZipFile, ZipInfo

ROOT = Path(__file__).resolve().parents[1]
FILES = (
    "Main.kt", "TravelLedger.kt", "TravelLedgerTests.kt", "extrato.tcl",
    "README.md", "ARQUITETURA.md", "docs/CANDIDATO.md",
    "docs/ENGENHARIA_REVERSA.md", "docs/GUIA_DE_VALIDACAO.md",
    "docs/SPEC-CATEGORIA-RELATORIO.md", "docs/SPEC-TOTAL-VALIDO.md",
    "docs/specs/ledger-stdin.md", "examples/despesas.tsv",
    "tests/test_ledger_stdin.py", "tests/test_legacy_tsv.py",
    "scripts/package_candidate.py", "scripts/verify_candidate.py", "scripts/benchmark.py",
)


def build(output):
    entries = {}
    for name in FILES:
        path = ROOT / name
        if not path.is_file() or path.resolve() != path:
            raise ValueError("Arquivo permitido ausente ou não regular")
        entries[name] = path.read_bytes()
    entries["MANIFEST.json"] = (json.dumps({
        "version": "0.1.1", "status": "internal-source-candidate",
        "sha256": {name: hashlib.sha256(data).hexdigest() for name, data in entries.items()},
    }, sort_keys=True, indent=2) + "\n").encode()
    with ZipFile(output, "x") as archive:
        for name, data in sorted(entries.items()):
            info = ZipInfo(name, (1980, 1, 1, 0, 0, 0))
            info.create_system = 3
            info.external_attr = 0o100644 << 16
            archive.writestr(info, data)
    return hashlib.sha256(output.read_bytes()).hexdigest()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    print(build(parser.parse_args().output))
