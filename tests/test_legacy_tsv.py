"""Regressões TSV da CLI legada com participantes e despesas fictícios."""
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest

JAR = Path(sys.argv.pop(1)).resolve()


class LegacyTsvTests(unittest.TestCase):
    def setUp(self):
        tmp = TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.path = Path(tmp.name) / "despesas.tsv"
        self.content = "pagador\tcentavos\nÍris\t5\n".encode("utf-8")
        self.path.write_bytes(self.content)

    def cli(self, *args):
        return subprocess.run(
            ["java", "-jar", str(JAR), *args, str(self.path)],
            capture_output=True, encoding="utf-8", timeout=15,
        )

    def test_delimiters_are_rejected_before_output_in_both_modes(self):
        for delimiter in ("\t", "\r", "\n", "\r\n"):
            for options in ((), ("--resumo",)):
                with self.subTest(delimiter=delimiter, options=options):
                    result = self.cli(*options, f"Íris,Nilo{delimiter}do Vale")
                    self.assertEqual(result.returncode, 2)
                    self.assertEqual(result.stdout, "")
                    self.assertIn("Participante contém delimitador TSV", result.stderr)
        self.assertEqual(self.path.read_bytes(), self.content)

    def test_plain_unicode_and_spaces_keep_existing_output(self):
        people = "Íris,Nilo do Vale"
        transfers = self.cli(people)
        self.assertEqual(transfers.returncode, 0, transfers.stderr)
        self.assertEqual(transfers.stdout.splitlines(), ["Nilo do Vale\tÍris\t2 centavos"])
        summary = self.cli("--resumo", people)
        self.assertEqual(summary.returncode, 0, summary.stderr)
        self.assertEqual(summary.stdout.splitlines(), [
            "participante\tpago_centavos\tcota_centavos\tsaldo_centavos",
            "Íris\t5\t3\t2",
            "Nilo do Vale\t0\t2\t-2",
        ])


if __name__ == "__main__":
    unittest.main()
