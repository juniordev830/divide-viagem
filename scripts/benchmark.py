"""Measure end-to-end JVM startup + local parsing and totals on synthetic records."""
import base64
from pathlib import Path
from statistics import median
import subprocess
import sys
import tempfile
from time import perf_counter

jar = Path(sys.argv[1]).resolve()
def cli(*args):
    return subprocess.check_output(["java", "-jar", str(jar), *args])

demo = cli("--ledger-demo-tsv").splitlines()
template = next(row for row in demo if row.startswith(b"expense\t")).split(b"\t")
participants = [row for row in demo if not row.startswith(b"expense\t")]
with tempfile.TemporaryDirectory() as tmp:
    path = Path(tmp) / "synthetic.tsv"
    for size in (100, 1000, 5000):
        records = []
        for i in range(size):
            fields = template[:]
            fields[1] = base64.urlsafe_b64encode(f"fixture-{i}".encode()).rstrip(b"=")
            fields[3] = b"100"
            records.append(b"\t".join(fields))
        payload = b"\n".join(participants + records) + b"\n"
        path.write_bytes(payload)
        samples = []
        for run in range(6):
            start = perf_counter()
            result = cli("--ledger-report", str(path), "--totais")
            elapsed = (perf_counter() - start) * 1000
            assert result.splitlines() == [b"despesas\ttotal_centavos", f"{size}\t{100*size}".encode()]
            assert path.read_bytes() == payload
            if run:
                samples.append(elapsed)
        print(f"{size} despesas: {len(payload)} bytes, mediana {median(samples):.2f} ms (5 execuções CLI)")
