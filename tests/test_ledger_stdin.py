"""Smoke de CLI real, sem pagamentos ou dados reais."""
from base64 import urlsafe_b64encode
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
    def test_file_diagnostics_are_private_and_reject_leaf_links(self):
        content = cli("--ledger-demo-tsv").stdout
        with TemporaryDirectory() as tmp:
            root = Path(tmp)
            original = root / "private-fixture.tsv"
            original.write_bytes(content)
            alias = root / "private-link.tsv"
            alias.symlink_to(original)
            for target in (root / "private-missing.tsv", root, alias):
                for args in (("--ledger-report", str(target), "--validar"),
                             ("--resumo", "Ana,Bia,Caio", str(target))):
                    with self.subTest(target=target.name, mode=args[0]):
                        result = cli(*args)
                        self.assertEqual(result.returncode, 2)
                        self.assertEqual(result.stdout, b"")
                        self.assertNotIn(str(root).encode(), result.stderr)
                        self.assertIn(b"regular", result.stderr)
            self.assertEqual(original.read_bytes(), content)
            self.assertTrue(alias.is_symlink())

    def test_invalid_numeric_fields_do_not_echo_private_content(self):
        data = cli("--ledger-demo-tsv").stdout.splitlines()
        for kind, field in ((b"participant", 2), (b"expense", 3), (b"expense", 5)):
            lines = list(data)
            index = next(i for i, row in enumerate(lines) if row.startswith(kind + b"\t"))
            columns = lines[index].split(b"\t")
            confidential = b"PRIVATE_TOKEN_123\x1b[31m"
            columns[field] = (b"QW5h:" if field == 5 else b"") + confidential
            lines[index] = b"\t".join(columns)
            payload = b"\n".join(lines) + b"\n"
            with self.subTest(kind=kind, field=field), TemporaryDirectory() as tmp:
                path = Path(tmp) / "ficticio.tsv"
                path.write_bytes(payload)
                for result in (cli("--ledger-report", "-", "--validar", payload=payload),
                               cli("--ledger-report", str(path), "--totais")):
                    self.assertEqual(result.returncode, 2)
                    self.assertEqual(result.stdout, b"")
                    self.assertNotIn(b"PRIVATE_TOKEN_123", result.stderr)
                    self.assertNotIn(b"\x1b", result.stderr)
                self.assertEqual(path.read_bytes(), payload)

    def test_filters_beneficiary_without_exposing_names_in_totals(self):
        demo = cli("--ledger-demo-tsv")
        self.assertEqual(demo.returncode, 0, demo.stderr)
        result = cli("--ledger-report", "-", "--beneficiario", "Caio", "--totais",
                     payload=demo.stdout)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stdout.splitlines(), [b"despesas\ttotal_centavos", b"1\t15000"])
        detail = cli("--ledger-report", "-", "--beneficiario", "Caio", payload=demo.stdout)
        self.assertEqual(detail.returncode, 0, detail.stderr)
        self.assertIn("Beneficiário selecionado: Caio".encode(), detail.stdout)
        unknown = cli("--ledger-report", "-", "--beneficiario", "Desconhecido",
                      payload=demo.stdout)
        self.assertNotEqual(unknown.returncode, 0)
        self.assertEqual(unknown.stdout, b"")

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

    def test_totals_only_exposes_counts_and_exact_cents(self):
        content = cli("--ledger-demo-tsv").stdout
        with TemporaryDirectory() as tmp:
            file = Path(tmp) / "viagem.tsv"
            file.write_bytes(content)
            for options, row in (
                (("--totais",), "2\t19550"),
                (("--categoria=--totais", "--totais"), "0\t0"),
                (("--categoria", "hospedagem", "--totais", "--pagador", "Ana"), "1\t15000"),
                (("--pagador", "Ana", "--categoria", "alimentação", "--totais"), "0\t0"),
            ):
                with self.subTest(options=options):
                    for result in (cli("--ledger-report", str(file), *options),
                                   cli("--ledger-report", "-", *options, payload=content)):
                        self.assertEqual(result.returncode, 0, result.stderr)
                        self.assertEqual(result.stdout.decode().splitlines(),
                                         ["despesas\ttotal_centavos", row])
                        self.assertEqual(result.stderr, b"")
            self.assertEqual(file.read_bytes(), content)

    def test_totals_rejects_incompatible_flags_and_validates_input(self):
        content = cli("--ledger-demo-tsv").stdout
        for options in (("--despesa", "hotel", "--totais"),
                        ("--totais", "--totais"),
                        ("--totais", "--categoria"),
                        ("--categoria", "--totais"),
                        ("--categoria", "--totais", "--pagador", "Ana")):
            with self.subTest(options=options):
                result = cli("--ledger-report", "-", *options, payload=content)
                self.assertEqual(result.returncode, 2)
                self.assertEqual(result.stdout, b"")
        invalid = cli("--ledger-report", "-", "--totais", payload=content + b"registro-invalido\n")
        self.assertEqual(invalid.returncode, 2)
        self.assertEqual(invalid.stdout, b"")

    def test_validacao_confere_a_entrada_sem_emitir_relatorio(self):
        demo = cli("--ledger-demo-tsv")
        self.assertEqual(demo.returncode, 0, demo.stderr)
        with TemporaryDirectory() as tmp:
            path = Path(tmp) / "ficticio.tsv"
            path.write_bytes(demo.stdout)
            for result in (cli("--ledger-report", str(path), "--validar"),
                           cli("--ledger-report", "-", "--validar", payload=demo.stdout)):
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertEqual(result.stdout.decode().splitlines(), ["Livro TSV válido."])
                self.assertEqual(result.stderr, b"")
            self.assertEqual(path.read_bytes(), demo.stdout)

    def test_validacao_rejeita_entrada_invalida_e_opcoes_incompativeis(self):
        dados = cli("--ledger-demo-tsv").stdout
        invalido = cli("--ledger-report", "-", "--validar", payload=dados + b"registro-invalido\n")
        self.assertEqual(invalido.returncode, 2)
        self.assertEqual(invalido.stdout, b"")
        for flags in (("--totais",), ("--despesa", "hotel"), ("--categoria", "hospedagem"),
                      ("--validar",)):
            with self.subTest(flags=flags):
                r = cli("--ledger-report", "-", *flags, "--validar", payload=dados)
                self.assertEqual(r.returncode, 2)
                self.assertEqual(r.stdout, b"")

    def test_unknown_option_is_not_consumed_as_a_filter_value(self):
        content = cli("--ledger-demo-tsv").stdout
        for flag in ("--categoria", "--pagador", "--beneficiario", "--despesa"):
            with self.subTest(flag=flag):
                result = cli("--ledger-report", "-", flag, "--totias", payload=content)
                self.assertEqual(result.returncode, 2)
                self.assertEqual(result.stdout, b"")
                self.assertIn(b"Uso:", result.stderr)
        explicit = cli("--ledger-report", "-", "--categoria=--totias", "--totais",
                       payload=content)
        self.assertEqual(explicit.returncode, 0, explicit.stderr)
        self.assertEqual(explicit.stdout.splitlines(), [b"despesas\ttotal_centavos", b"0\t0"])

    def test_expense_details_show_exact_shares_after_saving(self):
        demo = cli("--ledger-demo-tsv")
        self.assertEqual(demo.returncode, 0, demo.stderr)
        rows = demo.stdout.decode().splitlines()
        for index, row in enumerate(rows):
            fields = row.split("\t")
            if fields[:2] == ["expense", urlsafe_b64encode(b"hotel").decode().rstrip("=")]:
                fields[3] = "10000"
                rows[index] = "\t".join(fields)
                break
        else:
            self.fail("A demonstração não contém a despesa de hotel")
        content = ("\n".join(rows) + "\n").encode()
        with TemporaryDirectory() as tmp:
            file = Path(tmp) / "viagem.tsv"
            file.write_bytes(content)
            detail = cli("--ledger-report", str(file), "--despesa", "hotel")
            self.assertEqual(detail.returncode, 0, detail.stderr)
            self.assertEqual(detail.stdout.decode().splitlines(), [
                "Despesa: hotel | Total: 100.00",
                "Pago por: Ana",
                "Cotas:",
                "Ana: 33.34",
                "Bia: 33.33",
                "Caio: 33.33",
            ])
            piped = cli("--ledger-report", "-", "--despesa", "hotel", payload=content)
            self.assertEqual(piped.returncode, 0, piped.stderr)
            self.assertEqual(piped.stdout, detail.stdout)
            self.assertEqual(file.read_bytes(), content)
        missing = cli("--ledger-report", "-", "--despesa", "inexistente", payload=content)
        self.assertEqual(missing.returncode, 2)
        self.assertEqual(missing.stdout, b"")
        self.assertIn("Despesa não encontrada", missing.stderr.decode())

    def test_filter_by_payer_keeps_exact_shares_after_reopening(self):
        demo = cli("--ledger-demo-tsv")
        self.assertEqual(demo.returncode, 0, demo.stderr)
        with TemporaryDirectory() as tmp:
            file = Path(tmp) / "viagem.tsv"
            file.write_bytes(demo.stdout)
            saved = cli("--ledger-report", str(file), "--pagador", "Ana")
            self.assertEqual(saved.returncode, 0, saved.stderr)
            report = saved.stdout.decode().splitlines()
            self.assertEqual(report[:2], ["Despesas: 1 | Total: 150.00", "Pagador selecionado: Ana"])
            self.assertIn("Ana: pago=150.00 devido=50.00 saldo=100.00", report)
            self.assertIn("Bia: pago=0.00 devido=50.00 saldo=-50.00", report)
            self.assertNotIn("alimentação: 45.50", report)
            piped = cli("--ledger-report", "-", "--pagador", "Ana", payload=demo.stdout)
            self.assertEqual(piped.returncode, 0, piped.stderr)
            self.assertEqual(piped.stdout, saved.stdout)
            self.assertEqual(file.read_bytes(), demo.stdout)

        empty = cli("--ledger-report", "-", "--pagador", "Caio", payload=demo.stdout)
        self.assertEqual(empty.returncode, 0, empty.stderr)
        self.assertEqual(empty.stdout.decode().splitlines()[:2],
                         ["Despesas: 0 | Total: 0.00", "Pagador selecionado: Caio"])
        self.assertIn("Caio: pago=0.00 devido=0.00 saldo=0.00", empty.stdout.decode())
        unknown = cli("--ledger-report", "-", "--pagador", "ana", payload=demo.stdout)
        self.assertEqual(unknown.returncode, 2)
        self.assertEqual(unknown.stdout, b"")
        self.assertIn("Participante desconhecido", unknown.stderr.decode())

    def test_payer_and_category_use_the_intersection(self):
        content = cli("--ledger-demo-tsv").stdout
        with TemporaryDirectory() as tmp:
            file = Path(tmp) / "viagem.tsv"
            file.write_bytes(content)
            options = ("--pagador", "Ana", "--categoria", "hospedagem")
            actual = cli("--ledger-report", str(file), *options)
            self.assertEqual(actual.returncode, 0, actual.stderr)
            lines = actual.stdout.decode().splitlines()
            self.assertEqual(lines[:3], ["Despesas: 1 | Total: 150.00",
                                        "Categoria selecionada: hospedagem", "Pagador selecionado: Ana"])
            self.assertIn("Bia: pago=0.00 devido=50.00 saldo=-50.00", lines)
            self.assertNotIn("alimentação: 45.50", lines)
            piped = cli("--ledger-report", "-", *options[2:], *options[:2], payload=content)
            self.assertEqual(piped.returncode, 0, piped.stderr)
            self.assertEqual(piped.stdout, actual.stdout)
            self.assertEqual(file.read_bytes(), content)

        empty = cli("--ledger-report", "-", "--categoria", "alimentação", "--pagador", "Ana",
                    payload=content)
        self.assertEqual(empty.returncode, 0, empty.stderr)
        self.assertIn("Despesas: 0 | Total: 0.00", empty.stdout.decode())
        for options in (("--categoria", "alimentação", "--categoria", "hospedagem"),
                        ("--despesa", "hotel", "--pagador", "Ana"),
                        ("--pagador", "ana", "--categoria", "hospedagem")):
            with self.subTest(options=options):
                invalid = cli("--ledger-report", "-", *options, payload=content)
                self.assertEqual(invalid.returncode, 2)
                self.assertEqual(invalid.stdout, b"")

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
