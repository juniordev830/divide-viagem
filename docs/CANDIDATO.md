# Candidato interno 0.1.1

A CLI local requer JDK 17+ e Kotlin 2.1.0 para compilar, sem bibliotecas
de terceiros além do runtime Kotlin/JDK. O ZIP de fontes não inclui runtime,
binários, dados reais ou credenciais. Não existe licença autoral declarada;
este candidato não concede direitos de redistribuição comercial.

Com Python 3, JDK e Kotlin instalados:

```sh
python3 scripts/package_candidate.py /tmp/divide-viagem-0.1.1.zip
python3 scripts/verify_candidate.py
python3 scripts/benchmark.py app.jar
```

O destino deve ser novo. O verificador gera dois ZIPs idênticos, valida
o manifesto SHA-256 e compila os fontes extraídos em diretório temporário,
sem buscar dependências. Para indicar o compilador, defina KOTLINC.
A medição inclui inicialização da JVM, leitura, validação e totais com
100, 1.000 e 5.000 despesas fictícias; cinco amostras após aquecimento,
sem afirmar SLA.

O formato ledger-v1 e o legado permanecem compatíveis. Para retornar à
versão anterior, preserve seus arquivos originais em local privado e compile
os fontes anteriores. Não há banco de dados, pagamentos ou sincronização.
A CLI não segue links simbólicos no componente final; use arquivos regulares
em pastas confiáveis. A verificação não garante segurança de diretórios
ancestrais hostis ou alterações simultâneas feitas por terceiros. Erros de
acesso não revelam o caminho. Base64 não é criptografia, e permissões dos
arquivos/exportações explícitas ficam sob responsabilidade do operador.
