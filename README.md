# Caderno de Princípios e Idiomas

Este é um dos cadernos de estudo da [Trilha dos cadernos](https://flaviolovatti.github.io/), que diz por onde começar e onde um continua o outro.

O que vem antes dos padrões, em dois níveis: os princípios SOLID e os idiomas do Java moderno, em Java puro e sem dependências. Cada exemplo tem:

- uma **demo executável** (`XxxDemo.java`) que roda as alternativas lado a lado e **falha** se qualquer afirmação dela deixar de valer;
- uma **página em `docs/`** com simulador interativo, diagramas, limites da técnica, técnicas vizinhas e perguntas de entrevista.

As páginas trazem cópias dos trechos marcados com `// <region>` nos arquivos Java, e o `scripts/check_docs.py` confere que as cópias continuam iguais ao código. Não há JUnit: a própria demo é o teste.

## Os dois níveis

Estude na ordem: cada nível usa o que o anterior construiu. O [índice](https://flaviolovatti.github.io/principios-e-idiomas/) mostra o que você domina ao fim de cada nível e guarda, no seu navegador, quais exemplos você já estudou.

1. **Os princípios SOLID**: cinco regras sobre onde uma mudança cai: quem pede, como entra o comportamento novo, o que um subtipo promete, o que cada cliente enxerga e para onde aponta a dependência.
2. **Idiomas do Java moderno**: padrões pequenos que o Java moderno deixa baratos: representar ausência, erro, recurso e um "um de poucos casos" de um jeito que o compilador confere.

É um bom ponto de partida: não pede nenhum outro caderno antes. Depois dele, vêm os padrões do GoF, que aplicam estes princípios com nome, como o [Strategy](https://flaviolovatti.github.io/padroes-gof/nivel-3/13-strategy.html) e o [Visitor](https://flaviolovatti.github.io/padroes-gof/nivel-4/22-visitor.html), e o [Value Object](https://flaviolovatti.github.io/modelagem-de-dominio/nivel-1/01-value-object.html), no centro do modelo de domínio.

## Como rodar

Requer JDK 25 ou mais recente. Não é preciso instalar o Maven: o wrapper (`./mvnw`) baixa a versão certa na primeira execução.

```bash
./mvnw -q compile exec:java                         # lista os exemplos
./mvnw -q compile exec:java -Dexec.args=3           # roda pelo número
./mvnw -q compile exec:java -Dexec.args=srp         # ou pelo id
```

Ou gere o jar uma vez e rode direto:

```bash
./mvnw -q package
java -jar target/principios-e-idiomas-1.0-SNAPSHOT.jar algebraic-data-types
```

Na IDE, abra a pasta como projeto Maven (pelo `pom.xml`) e rode o `main` de qualquer `XxxDemo`. A saída das demos é em UTF-8; se os acentos saírem quebrados no terminal, rode com `-Dstdout.encoding=UTF-8`.

## Conferindo as páginas

As páginas são HTML estático, e os trechos de código e as saídas que elas mostram são cópias. Um script confere que elas continuam em dia com o código e entre si (Launcher, navegação, índice, README, links, regiões de código e saídas das demos):

```bash
python3 scripts/check_docs.py              # conferências estáticas
python3 scripts/check_docs.py --run        # também compila e compara as saídas mostradas com as das demos
python3 scripts/check_docs.py --siblings   # também os links para os outros cadernos, clonados ao lado
scripts/run_all.sh                         # roda todas as demos e falha se alguma der erro
```

O GitHub Actions (`.github/workflows/check.yml`) roda, a cada push, o `run_all.sh` e o `check_docs.py --run`. O `--siblings` precisa dos outros cadernos clonados ao lado e fica para rodar localmente.

## Exemplos

| # | Exemplo | Nível | Cenário | Código | Página |
|---|---|---|---|---|---|
| 01 | Single Responsibility (SRP) | 1 · SOLID | Fechamento de pedidos com três equipes no mesmo arquivo | `srp` | [página](docs/nivel-1/01-srp.html) |
| 02 | Open/Closed (OCP) | 1 · SOLID | Motor de descontos do checkout na Black Friday | `ocp` | [página](docs/nivel-1/02-ocp.html) |
| 03 | Liskov Substitution (LSP) | 1 · SOLID | Carrinho com e-book, vale-presente e pré-venda | `lsp` | [página](docs/nivel-1/03-lsp.html) |
| 04 | Interface Segregation (ISP) | 1 · SOLID | Integrações da loja com marketplaces | `isp` | [página](docs/nivel-1/04-isp.html) |
| 05 | Dependency Inversion (DIP) | 1 · SOLID | Regra de prazo e frete do checkout | `dip` | [página](docs/nivel-1/05-dip.html) |
| 06 | Null Object | 2 · Idiomas | Checkout com cupom, visitante e fidelidade opcionais | `nullobject` | [página](docs/nivel-2/06-null-object.html) |
| 07 | Result (Either) | 2 · Idiomas | Finalização de compra com erros esperados | `result` | [página](docs/nivel-2/07-result.html) |
| 08 | Execute Around e Fluent Interface | 2 · Idiomas | Pool de conexões, transação e relatório fluente | `executearound` | [página](docs/nivel-2/08-execute-around.html) |
| 09 | Parser combinators | 2 · Idiomas | Filtros de pedidos escritos como texto: valor > 100 and (pais = BR or tipo = FISICO) | `combinators` | [página](docs/nivel-2/09-parser-combinators.html) |
| 10 | Tipos algébricos (sealed, records e switch) | 2 · Idiomas | Taxas por meio de pagamento: Pix, cartão, boleto e carteira | `adt` | [página](docs/nivel-2/10-algebraic-data-types.html) |

O código de cada exemplo fica em `src/main/java/principios/<pacote>`.

## Origem

Os dez exemplos vieram do [design-pattern-learning](https://github.com/flaviolovatti/design-pattern-learning), na reorganização por tema (antes 33, 34, 35, 36, 37, 39, 40, 47, 52 e 55).
