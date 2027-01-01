package principios;

import principios.adt.AdtDemo;
import principios.combinators.CombinatorsDemo;
import principios.dip.DipDemo;
import principios.executearound.ExecuteAroundDemo;
import principios.isp.IspDemo;
import principios.lsp.LspDemo;
import principios.nullobject.NullObjectDemo;
import principios.ocp.OcpDemo;
import principios.result.ResultDemo;
import principios.srp.SrpDemo;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Ponto de entrada único para todos os exemplos, na ordem de estudo.
 *
 * <pre>
 *   Launcher            lista os exemplos
 *   Launcher 3          roda o exemplo pelo número
 *   Launcher srp        roda o exemplo pelo id
 * </pre>
 *
 * Os exemplos estão em dois níveis, e cada nível usa o que o anterior construiu:
 * 1 os princípios SOLID, 2 idiomas do Java moderno.
 * Cada exemplo traz as alternativas lado a lado num pacote só, e cada demo tem o seu próprio {@code main}
 * e pode ser rodada direto pela IDE.
 * Para adicionar um exemplo novo: crie o pacote com a classe {@code XxxDemo} e registre uma linha em {@link #EXAMPLES}.
 */
public final class Launcher {

    @FunctionalInterface
    interface Demo {
        void run(String[] args) throws Exception;
    }

    record Example(String number, String id, String title, String doc, Demo demo) {
    }

    static final List<Example> EXAMPLES = List.of(
            // Nível 1 · Os princípios SOLID
            new Example("01", "srp", "Single Responsibility (SRP)", "nivel-1/01-srp.html", SrpDemo::main),
            new Example("02", "ocp", "Open/Closed (OCP)", "nivel-1/02-ocp.html", OcpDemo::main),
            new Example("03", "lsp", "Liskov Substitution (LSP)", "nivel-1/03-lsp.html", LspDemo::main),
            new Example("04", "isp", "Interface Segregation (ISP)", "nivel-1/04-isp.html", IspDemo::main),
            new Example("05", "dip", "Dependency Inversion (DIP)", "nivel-1/05-dip.html", DipDemo::main),
            // Nível 2 · Idiomas do Java moderno
            new Example("06", "null-object", "Null Object", "nivel-2/06-null-object.html", NullObjectDemo::main),
            new Example("07", "result", "Result (Either)", "nivel-2/07-result.html", ResultDemo::main),
            new Example("08", "execute-around", "Execute Around e Fluent Interface", "nivel-2/08-execute-around.html", ExecuteAroundDemo::main),
            new Example("09", "parser-combinators", "Parser combinators", "nivel-2/09-parser-combinators.html", CombinatorsDemo::main),
            new Example("10", "algebraic-data-types", "Tipos algébricos (sealed, records e switch)", "nivel-2/10-algebraic-data-types.html", AdtDemo::main)
    );

    private Launcher() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            printList();
            return;
        }
        Optional<Example> found = find(args[0]);
        if (found.isEmpty()) {
            System.out.println("Exemplo não encontrado: " + args[0]);
            printList();
            System.exit(1);
        }
        Example e = found.get();
        System.out.printf("▶ %s %s  (página: docs/%s)%n", e.number(), e.title(), e.doc());
        e.demo().run(Arrays.copyOfRange(args, 1, args.length));
    }

    static Optional<Example> find(String key) {
        String k = key.toLowerCase();
        return EXAMPLES.stream()
                .filter(e -> e.number().equals(k) || e.id().equals(k) || String.valueOf(Integer.parseInt(e.number())).equals(k))
                .findFirst();
    }

    private static void printList() {
        System.out.println("Uso: Launcher <número|id>\n");
        for (Example e : EXAMPLES) {
            System.out.printf("  %s  %-20s %s%n", e.number(), e.id(), e.title());
        }
    }
}
