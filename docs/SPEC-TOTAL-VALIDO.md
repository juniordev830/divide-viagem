# Total representável em centavos

O livro não deve aceitar uma despesa que impeça calcular o saldo,
emitir o relatório ou restaurar o TSV por exceder o total representável.

- Adição e substituição validam a soma de centavos antes de modificar o
  livro. Um erro preserva as despesas, a ordem e o total anteriores.
- A substituição desconta o valor antigo antes de somar o novo. Excluir
  uma despesa libera seu valor para registros futuros.
- O valor máximo representável continua válido. A prévia e a
  restauração TSV reaproveitam a mesma regra, sem alterar o formato.
- O rateio, o arredondamento e a CLI original não mudam.
