# Relatório do livro TSV pela entrada padrão

`--ledger-report -` lê um livro `ledger-v1` da entrada padrão, para compor
com ferramentas locais sem criar um arquivo intermediário.

- O mesmo conteúdo gera o mesmo relatório, inclusive com `--categoria`.
- Valem os 2.000.000 bytes, incluindo BOM, e a validação de UTF-8 do modo arquivo.
  Entrada inválida retorna código 2 sem relatório parcial.
- A opção não grava nem modifica o livro, nem altera saldos ou transferências.
  O caminho de arquivo e a CLI legada continuam disponíveis.
