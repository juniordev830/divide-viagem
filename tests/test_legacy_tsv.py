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

    def test_terminal_controls_rejected_without_echo(self):
        for control in ("\x1b", "\x7f", "\u202e", "\u2066"):
            for mode in ((), ("--resumo",)):
                with self.subTest(control=control, mode=mode):
                    result = self.cli(*mode, f"Íris,Nilo{control}do Vale")
                    self.assertEqual(result.returncode, 2)
                    self.assertEqual(result.stdout, "")
                    self.assertNotIn(control, result.stderr)
        self.assertEqual(self.path.read_bytes(), self.content)

    def test_invalid_expenses_report_physical_line_without_partial_output(self):
        for row, message in (
            ("Íris\t1.5", "centavos devem ser um inteiro"),
            ("Íris\t-1", "centavos devem ser um inteiro"),
            ("Íris\t9223372036854775808", "centavos devem ser um inteiro"),
            ("Íris\t1\textra", "esperadas duas colunas"),
            ("Outro\t1", "pagador não está entre os participantes"),
        ):
            invalid = (self.content.decode("utf-8") + "\n" + row + "\n").encode("utf-8")
            self.path.write_bytes(invalid)
            for mode in ((), ("--resumo",)):
                with self.subTest(row=row, mode=mode):
                    result = self.cli(*mode, "Íris,Nilo")
                    self.assertEqual(result.returncode, 2)
                    self.assertEqual(result.stdout, "")
                    self.assertIn("Linha 4: " + message, result.stderr)
                    self.assertEqual(self.path.read_bytes(), invalid)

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
