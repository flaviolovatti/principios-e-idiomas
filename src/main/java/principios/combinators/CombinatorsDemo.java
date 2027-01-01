package principios.combinators;

import static principios.common.Console.say;
import static principios.common.Console.title;

import principios.combinators.after.ParserRecursivo;
import principios.combinators.before.FiltroPorString;
import principios.combinators.modern.Combinadores;
import principios.common.Checks;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Demo de parser (descida recursiva e combinadores) para filtros de pedidos, em 4 cenários.
 * A descida recursiva é a mesma técnica do RuleParser do exemplo 23 (Interpreter); aqui ela serve de base de
 * comparação para os combinadores. Acompanhe a saída junto com docs/nivel-2/09-parser-combinators.html.
 */
public class CombinatorsDemo {

    static final List<String> ERRADOS = List.of("valor 100", "(valor > 100", "valor > 100 pais = BR");

    static List<String> ids(java.util.function.Predicate<Map<String, Object>> f) {
        return Ast.PEDIDOS.stream().filter(f).map(p -> (String) p.get("id")).toList();
    }

    public static void main(String[] args) {
        Locale.setDefault(Locale.forLanguageTag("pt-BR"));
        scenario1_before();
        scenario2_recursiveDescent();
        scenario3_combinators();
        scenario4_extend();
    }

    static void scenario1_before() {
        title("Cenário 1 — Antes: split de texto, sem parênteses");
        String simples = "valor > 100 and pais = BR";
        List<String> simplesIds = ids(p -> FiltroPorString.aceita(simples, p));
        say("\"%s\" → %s", simples, simplesIds);
        String comParenteses = "valor > 100 and (pais = BR or tipo = FISICO)";
        List<String> comParentesesIds = ids(p -> FiltroPorString.aceita(comParenteses, p));
        say("\"%s\" → %s   ← sem erro nenhum, e a resposta certa seria [p1, p2]", comParenteses, comParentesesIds);
        Checks.equal(List.of("p1"), simplesIds, "antes: o filtro simples acerta [p1]");
        Checks.equal(List.of(), comParentesesIds, "antes: com parênteses o split devolve [] em silêncio");
        Ast semParenteses = ParserRecursivo.analisar(simples);
        Checks.equal(simplesIds, ids(p -> Ast.avaliar(semParenteses, p)), "depois = antes no filtro sem parênteses");
        say("sem parênteses, o único jeito de escrever a regra é duplicar o que está dentro deles.");
    }

    static void scenario2_recursiveDescent() {
        title("Cenário 2 — A base: a descida recursiva do Interpreter (23), na gramática deste filtro");
        say("é o desenho do RuleParser do 23: uma função por regra, do que liga mais fraco (or) ao mais forte (parênteses).");
        List<List<String>> resultados = new java.util.ArrayList<>();
        for (String f : List.of("valor > 100 and (pais = BR or tipo = FISICO)", "valor > 100 and pais = BR or tipo = FISICO")) {
            Ast ast = ParserRecursivo.analisar(f);
            List<String> achados = ids(p -> Ast.avaliar(ast, p));
            resultados.add(achados);
            say("\"%s\" → %s", f, achados);
        }
        Checks.equal(List.of(List.of("p1", "p2"), List.of("p1", "p2", "p4")), resultados,
                "descida recursiva: parênteses respeitados e and liga antes de or");
        int recusados = 0;
        say("a segunda não tem parênteses: \"and\" liga antes de \"or\", então é (valor > 100 e BR) ou FISICO.");
        for (String ruim : ERRADOS) {
            try {
                ParserRecursivo.analisar(ruim);
            } catch (IllegalArgumentException e) {
                recusados++;
                say("\"%s\" → %s", ruim, e.getMessage());
            }
        }
        Checks.equal(ERRADOS.size(), recusados, "descida recursiva: os 3 textos errados são recusados com erro");
    }

    static void scenario3_combinators() {
        title("Cenário 3 — Java moderno: combinadores, a gramática é a própria definição");
        String f = "valor > 100 and (pais = BR or tipo = FISICO)";
        Ast ast = Combinadores.analisar(f, false);
        List<String> achados = ids(p -> Ast.avaliar(ast, p));
        say("\"%s\" → %s", f, achados);
        Checks.equal(ParserRecursivo.analisar(f), ast, "combinadores = descida recursiva: a mesma árvore");
        Checks.equal(List.of("p1", "p2"), achados, "combinadores: o filtro com parênteses dá [p1, p2]");
        Checks.equal(ParserRecursivo.analisar("valor > 100 and pais = BR or tipo = FISICO"),
                Combinadores.analisar("valor > 100 and pais = BR or tipo = FISICO", false), "combinadores = descida recursiva na precedência");
        say("árvore: %s", ast);
        say("os mesmos textos errados do cenário 2, nos dois parsers:");
        for (String ruim : ERRADOS) {
            say("  \"%s\"", ruim);
            String aMao = erro(() -> ParserRecursivo.analisar(ruim));
            String comb = erro(() -> Combinadores.analisar(ruim, false));
            say("    à mão:        %s", aMao);
            say("    combinadores: %s", comb);
            Checks.that(!aMao.equals("aceito") && !comb.equals("aceito"), "os dois parsers recusam \"" + ruim + "\"");
        }
        say("o combinador simples só sabe que não casou. A mensagem boa da descida recursiva tem de ser construída à parte.");
    }

    static String erro(Runnable analisar) {
        try {
            analisar.run();
            return "aceito";
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }

    static void scenario4_extend() {
        title("Cenário 4 — Estender a linguagem: acrescentar \"not\" é uma linha na gramática");
        String f = "not pais = BR and valor > 100";
        boolean recusado = false;
        try {
            Combinadores.analisar(f, false);
        } catch (IllegalArgumentException e) {
            recusado = true;
            say("sem a extensão: %s", e.getMessage());
        }
        Checks.that(recusado, "sem a extensão o \"not\" é recusado");
        Ast ast = Combinadores.analisar(f, true);
        List<String> achados = ids(p -> Ast.avaliar(ast, p));
        say("com a extensão: \"%s\" → %s", f, achados);
        Checks.equal(new Ast.E(new Ast.Nao(new Ast.Cmp("pais", "=", "BR")), new Ast.Cmp("valor", ">", 100L)), ast,
                "com a extensão: not liga mais forte que and");
        Checks.equal(List.of("p2", "p3"), achados, "com a extensão: fora do BR e acima de 100 dá [p2, p3]");
        say("árvore: %s", ast);
        say("no RuleParser do 23, o \"não\" também é um método curto. O ganho dos combinadores não é tamanho:");
        say("é a gramática virar um valor que se monta, se combina e se estende em tempo de execução.");
    }
}
