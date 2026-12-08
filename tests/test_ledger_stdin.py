"""Smoke de CLI real, sem pagamentos ou dados reais."""
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest

JAR = Path(sys.argv.pop(1)).resolve()
MAX_BYTES = 2_000_000


def cli(*args, payload=b""):
    return subprocess.run(
        ["java", "-jar", str(JAR), *args],
        input=payload, capture_output=True, timeout=15,
    )


class LedgerStdinTests(unittest.TestCase):
    def test_matches_file_with_bom_and_category(self):
        demo = cli("--ledger-demo-tsv")
        self.assertEqual(demo.returncode, 0, demo.stderr)
        content = b"\xef\xbb\xbf" + demo.stdout
        with TemporaryDirectory() as tmp:
            file = Path(tmp) / "ficticio.tsv"
            file.write_bytes(content)
            for options in ((), ("--categoria", "alimentação")):
                with self.subTest(options=options):
                    piped = cli("--ledger-report", "-", *options, payload=content)
                    saved = cli("--ledger-report", str(file), *options)
                    self.assertEqual(piped.returncode, 0, piped.stderr)
                    self.assertEqual(saved.returncode, 0, saved.stderr)
                    self.assertEqual(piped.stdout, saved.stdout)
                    self.assertEqual(piped.stderr, b"")
            self.assertEqual(file.read_bytes(), content)

    def test_stdin_rejects_invalid_utf8_and_counts_the_bom(self):
        book = cli("--ledger-demo-tsv").stdout
        padded = (b"\xef\xbb\xbf" + book).ljust(MAX_BYTES, b" ")
        self.assertEqual(len(padded), MAX_BYTES)
        maximum = cli("--ledger-report", "-", payload=padded)
        self.assertEqual(maximum.returncode, 0, maximum.stderr)
        over = cli("--ledger-report", "-", payload=padded + b" ")
        self.assertEqual(over.returncode, 2)
        self.assertEqual(over.stdout, b"")
        self.assertIn(b"2 MB", over.stderr)
        invalid = cli("--ledger-report", "-", payload=b"ledger-v1\n\xff")
        self.assertEqual(invalid.returncode, 2)
        self.assertEqual(invalid.stdout, b"")
        self.assertIn(b"Erro:", invalid.stderr)
        self.assertNotIn(b"Arquivo", invalid.stderr)


if __name__ == "__main__":
    unittest.main()
