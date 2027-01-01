package principios.executearound;

import static principios.common.Console.brl;
import static principios.common.Console.say;
import static principios.common.Console.section;
import static principios.common.Console.title;

import principios.common.Checks;
import principios.executearound.Sample.Order;
import principios.executearound.Sample.Status;
import principios.executearound.after.Exports;
import principios.executearound.after.Report;
import principios.executearound.after.Timing;
import principios.executearound.after.Transactions;
import principios.executearound.before.CancelService;
import principios.executearound.before.CheckoutService;
import principios.executearound.before.ExportJob;
import principios.executearound.before.ReportQuery;
import principios.executearound.before.TransferService;
import principios.executearound.modern.Db;
import principios.executearound.modern.Reports;
import principios.executearound.modern.Stock;

import java.io.IOException;
import java.sql.SQLException;
import java.time.Month;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Demo do Execute Around e da Fluent Interface com recursos da loja em 4 cenários.
 * Acompanhe a saída junto com docs/nivel-2/08-execute-around.html.
 */
public class ExecuteAroundDemo {

    static final int CANCELS = 33;
    static final String FILE = "pedidos-2026-12.csv";

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.forLanguageTag("pt-BR"));
        scenario1_leaks();
        scenario2_maskingAndSetters();
        scenario3_after();
        scenario4_modern();
    }

    static void scenario1_leaks() {
        title("Cenário 1 — Antes: o try/finally copiado em quatro classes, e duas cópias erradas");
        Pool pool = new Pool(Sample.store(), 10);
        CancelService cancel = new CancelService(pool);
        CheckoutService checkout = new CheckoutService(pool);

        section("O app cancela P-7001 a P-7033 (pool de 10 conexões)");
        int refused = 0;
        for (int i = 1; i <= CANCELS; i++) {
            String r = cancel.cancel("P-" + (7000 + i));
            if (r.startsWith("recusado")) {
                refused++;
                if (refused <= 2 || refused == 10) {
                    say("P-%d → %s   (conexões em uso: %d)", 7000 + i, r, pool.open());
                }
            }
        }
        say("%d recusas; conexões em uso depois do lote: %d de %d", refused, pool.open(), pool.max());
        say("💥 Cada recusa saiu pelo catch, sem rollback e sem close: %d conexões que nunca voltaram.", pool.open());
        Checks.equal(10, refused, "antes: 10 dos 33 cancelamentos são recusados");
        Checks.equal(10, pool.open(), "antes: cada recusa vaza uma conexão, o pool fica 10 de 10");

        section("Em seguida, 5 clientes tentam fechar a compra");
        for (int i = 1; i <= 5; i++) {
            String placedBefore = checkout.place("P-80" + String.format("%02d", i));
            say("checkout P-80%02d → %s", i, placedBefore);
            Checks.that(placedBefore.contains("pool esgotado"), "antes: o checkout correto falha por falta de conexão");
        }
        say("💥 O checkout está certo, mas não tem conexão: o vazamento de outra classe parou a loja.");

        section("Transferências de 5 unidades a partir do CD-SP");
        Pool p2 = new Pool(Sample.store(), 10);
        TransferService transfer = new TransferService(p2);
        int total0 = p2.store().totalStock();
        for (String to : List.of("CD-RJ", "CD-PE", "CD-MG", "CD-PE")) {
            say("CD-SP → %s: %s", to, transfer.transfer("CD-SP", to, 5));
        }
        say("estoque: CD-SP %d · total %d → %d", p2.store().stock("CD-SP"), total0, p2.store().totalStock());
        say("💥 %d unidades sumiram: o return do meio saiu sem rollback, e o driver fez COMMIT do débito ao fechar (%d COMMITs implícitos).",
                total0 - p2.store().totalStock(), p2.implicitCommits());
        Checks.equal(10, total0 - p2.store().totalStock(), "antes: 10 unidades somem nas 2 transferências para destino inativo");
        Checks.equal(2, p2.implicitCommits(), "antes: 2 COMMITs implícitos do débito no close");
    }

    static void scenario2_maskingAndSetters() {
        title("Cenário 2 — Antes: a exceção do close() esconde a causa, e a consulta com setters");
        List<Order> orders = Sample.orders();

        section("Exportação noturna com disco livre");
        Exception withSpace = exportBefore(Disk.withSpace(), orders);
        section("A mesma exportação com o disco cheio");
        Exception full = exportBefore(Disk.full(), orders);
        Checks.that(withSpace != null && withSpace.getMessage().contains("P-7013"), "antes: com disco livre, a causa é o P-7013 sem cliente");
        Checks.that(full != null && full.getMessage().contains("disco cheio") && full.getSuppressed().length == 0,
                "antes: com disco cheio, a exceção do close esconde a causa (0 suprimidas)");
        say("💥 O log mostra o disco, e a causa real (o P-7013 sem cliente) sumiu: o finally lançou por cima.");

        section("Relatório \"receita paga por região em dezembro, top 3\"");
        ReportQuery q = new ReportQuery();
        q.setStatus(Status.PAGO);
        q.setLimit(3);
        Map<String, Long> forgot = q.run(orders);   // esqueceram o setMonth
        print(forgot);
        say("certo (só dezembro):");
        Map<String, Long> right = Report.of(orders).where(Status.PAGO).in(Month.DECEMBER).top(3);
        print(right);
        Checks.that(!ordered(forgot).equals(ordered(right)), "antes: sem setMonth o top 3 sai diferente do de dezembro");
        say("💥 Sem setMonth, a consulta roda sobre novembro e dezembro: nada obriga a informar o período.");

        section("A mesma instância reaproveitada para \"todos os pedidos de dezembro\"");
        q.setMonth(Month.DECEMBER);
        q.setLimit(0);
        long reused = q.run(orders).values().stream().mapToLong(Long::longValue).sum();
        long all = orders.stream().filter(o -> o.month() == Month.DECEMBER).mapToLong(Order::amountCents).sum();
        say("total do relatório: %s · total real de dezembro: %s", brl(reused), brl(all));
        long paidDecember = orders.stream().filter(o -> o.month() == Month.DECEMBER && o.status() == Status.PAGO).mapToLong(Order::amountCents).sum();
        Checks.equal(paidDecember, reused, "antes: a instância reaproveitada ainda filtra PAGO");
        Checks.that(reused < all, "antes: o relatório reaproveitado soma menos que o total de dezembro");
        say("💥 O setStatus(PAGO) da consulta anterior continuou lá: enviados e cancelados ficaram de fora.");
    }

    static Exception exportBefore(Disk disk, List<Order> orders) {
        try {
            new ExportJob(disk).export(FILE, orders);
            say("exportados: %d", disk.linesWritten());
            return null;
        } catch (Exception e) {
            say("log: falha na exportação: %s", e.getMessage());
            say("     suprimidas: %d · arquivos abertos: %d", e.getSuppressed().length, disk.openFiles());
            return e;
        }
    }

    static void scenario3_after() throws Exception {
        title("Cenário 3 — Depois: Execute Around para conexão, arquivo e medição, e a interface fluente");
        Pool pool = new Pool(Sample.store(), 10);
        principios.executearound.after.CancelService cancel = new principios.executearound.after.CancelService(pool);

        section("Os mesmos 33 cancelamentos, com inTransaction(pool, c -> ...)");
        int refused = 0;
        for (int i = 1; i <= CANCELS; i++) {
            if (cancel.cancel("P-" + (7000 + i)).startsWith("recusado")) {
                refused++;
            }
        }
        say("%d recusas · %d ROLLBACKs · conexões em uso: %d de %d", refused, pool.rollbacks(), pool.open(), pool.max());
        int placed = 0;
        for (int i = 1; i <= 5; i++) {
            String id = "P-80" + String.format("%02d", i);
            placed += Transactions.inTransaction(pool, c -> {
                c.insertOrder(id);
                return 1;
            });
        }
        say("os 5 checkouts seguintes: %d gravados", placed);
        Checks.equal(10, refused, "depois = antes nas 10 recusas");
        Checks.equal(List.of(10, 0), List.of(pool.rollbacks(), pool.open()), "depois: 10 ROLLBACKs e nenhuma conexão vazada");
        Checks.equal(5, placed, "depois: os 5 checkouts gravam");

        section("timed(...) em volta de dois cancelamentos (relógio simulado: 15 ms por comando)");
        List<String> log = new ArrayList<>();
        for (String id : List.of("P-7034", "P-7036")) {
            try {
                Timing.timed(pool.store(), log, "cancelar " + id, () -> Transactions.inTransaction(pool, c -> {
                    c.cancel(id);
                    return null;
                }));
            } catch (SQLException e) {
                // a medição já foi registrada
            }
        }
        log.forEach(l -> say("métrica: %s", l));
        Checks.equal(List.of("cancelar P-7034 · ok · 15 ms", "cancelar P-7036 · falhou · 15 ms"), log, "depois: timed mede o sucesso e a falha");
        say("A falha também tem duração: o finally do timed registra os dois caminhos.");

        section("As mesmas transferências; o destino inativo agora é exceção");
        Pool p2 = new Pool(Sample.store(), 10);
        principios.executearound.after.TransferService transfer = new principios.executearound.after.TransferService(p2);
        int total0 = p2.store().totalStock();
        for (String to : List.of("CD-RJ", "CD-PE", "CD-MG", "CD-PE")) {
            say("CD-SP → %s: %s", to, transfer.transfer("CD-SP", to, 5));
        }
        say("estoque: CD-SP %d · total %d → %d · COMMITs implícitos: %d", p2.store().stock("CD-SP"), total0, p2.store().totalStock(), p2.implicitCommits());
        Checks.equal(List.of(90, total0, 0), List.of(p2.store().stock("CD-SP"), p2.store().totalStock(), p2.implicitCommits()),
                "depois: só as 2 transferências válidas debitam, o total se conserva, 0 COMMITs implícitos");

        section("Exportação com o disco cheio, via withExportFile");
        Disk disk = Disk.full();
        Exception exportError = null;
        try {
            Exports.withExportFile(disk, FILE, f -> {
                for (Order o : Sample.orders()) {
                    f.write(ExportFile.line(o));
                }
            });
        } catch (Exception e) {
            say("log: falha na exportação: %s", e.getMessage());
            for (Throwable s : e.getSuppressed()) {
                say("     suprimida: %s", s.getMessage());
            }
            say("     arquivos abertos: %d", disk.openFiles());
            exportError = e;
        }
        checkCauseKept(exportError, "depois");
        Checks.equal(0, disk.openFiles(), "depois: withExportFile fecha o arquivo");

        section("O relatório como frase: Report.of(orders).where(PAGO).in(DECEMBER).top(3)");
        List<Order> orders = Sample.orders();
        Report base = Report.of(orders);
        Map<String, Long> fluent = base.where(Status.PAGO).in(Month.DECEMBER).top(3);
        print(fluent);
        long all = base.in(Month.DECEMBER).top(6).values().stream().mapToLong(Long::longValue).sum();
        say("base.in(DECEMBER).top(6) soma %s: o where(PAGO) de antes não vazou para cá", brl(all));
        Checks.equal(List.of(Map.entry("BA", 231915L), Map.entry("RJ", 193856L), Map.entry("PR", 156230L)), ordered(fluent),
                "depois: top 3 pago de dezembro em ordem decrescente");
        Checks.equal(orders.stream().filter(o -> o.month() == Month.DECEMBER).mapToLong(Order::amountCents).sum(), all,
                "depois: o where(PAGO) não vaza para a base reaproveitada");
        boolean rejected = false;
        try {
            base.in(Month.DECEMBER).top(0);
        } catch (IllegalArgumentException e) {
            say("top(0) → %s", e.getMessage());
            rejected = true;
        }
        Checks.that(rejected, "depois: top(0) é recusado");
        say("E sem in(...) não existe top(...): o período deixou de ser esquecível, porque o compilador não oferece o método.");
    }

    static void scenario4_modern() throws Exception {
        title("Cenário 4 — Moderno: try-with-resources, o rollback como padrão e records com withers");
        Pool pool = new Pool(Sample.store(), 10);
        Db db = new Db(pool);

        section("Db.inTransaction(c -> ...) com try-with-resources por dentro");
        int refused = 0;
        for (int i = 1; i <= CANCELS; i++) {
            String id = "P-" + (7000 + i);
            try {
                db.inTransaction(c -> {
                    c.cancel(id);
                    return null;
                });
            } catch (SQLException e) {
                refused++;
            }
        }
        say("%d recusas · %d ROLLBACKs · conexões em uso: %d de %d", refused, pool.rollbacks(), pool.open(), pool.max());
        Checks.equal(List.of(10, 10, 0), List.of(refused, pool.rollbacks(), pool.open()), "moderno = depois: 10 recusas, 10 ROLLBACKs, 0 conexões vazadas");

        section("A transferência com o return no meio, como no antes");
        Pool p2 = new Pool(Sample.store(), 10);
        Stock stock = new Stock(new Db(p2));
        int total0 = p2.store().totalStock();
        for (String to : List.of("CD-RJ", "CD-PE", "CD-MG", "CD-PE")) {
            say("CD-SP → %s: %s", to, stock.transfer("CD-SP", to, 5));
        }
        say("estoque: CD-SP %d · total %d → %d · COMMITs implícitos: %d", p2.store().stock("CD-SP"), total0, p2.store().totalStock(), p2.implicitCommits());
        say("O return continua lá. O que mudou é o padrão: sem commit(), o close() faz ROLLBACK.");
        Checks.equal(List.of(90, total0, 0), List.of(p2.store().stock("CD-SP"), p2.store().totalStock(), p2.implicitCommits()),
                "moderno = depois no estoque: o close sem commit faz ROLLBACK");

        section("Exportação com try-with-resources e o disco cheio");
        Disk disk = Disk.full();
        Exception exportError = null;
        try (ExportFile f = ExportFile.open(disk, FILE)) {
            for (Order o : Sample.orders()) {
                f.write(ExportFile.line(o));
            }
        } catch (IOException | IllegalStateException e) {
            say("log: falha na exportação: %s", e.getMessage());
            for (Throwable s : e.getSuppressed()) {
                say("     suprimida: %s", s.getMessage());
            }
            exportError = e;
        }
        checkCauseKept(exportError, "moderno");
        Checks.equal(0, disk.openFiles(), "moderno: try-with-resources fecha o arquivo");
        say("Mesmo resultado do Exports.withExportFile, sem escrever o addSuppressed: o compilador gera.");

        section("Reports.Report como record: of(orders, DECEMBER).where(PAGO)");
        Reports.Report r = Reports.Report.of(Sample.orders(), Month.DECEMBER).where(Status.PAGO);
        say("%s", r);
        print(r.rows());
        Map<String, Long> classic = Report.of(Sample.orders()).where(Status.PAGO).in(Month.DECEMBER).top(3);
        say("igual ao clássico: %s", r.rows().equals(classic));
        Checks.equal(ordered(classic), ordered(r.rows()), "moderno = clássico no top 3, na mesma ordem");
        boolean rejected = false;
        try {
            r.top(0);
        } catch (IllegalArgumentException e) {
            say("r.top(0) → %s", e.getMessage());
            rejected = true;
        }
        Checks.that(rejected, "moderno: r.top(0) é recusado");
        say("Builder × Fluent Interface: o builder (08) acumula e termina num build(); aqui cada passo já é um relatório válido.");
    }

    /** A causa real (P-7013) fica como principal e o disco cheio vem como suprimida. */
    static void checkCauseKept(Exception e, String who) {
        Checks.that(e != null && e.getMessage().contains("P-7013"), who + ": a causa real (P-7013) é a exceção principal");
        Checks.that(e.getSuppressed().length == 1 && e.getSuppressed()[0].getMessage().contains("disco cheio"),
                who + ": o disco cheio aparece como suprimida");
    }

    static List<Map.Entry<String, Long>> ordered(Map<String, Long> rows) {
        return rows.entrySet().stream().map(e -> Map.entry(e.getKey(), e.getValue())).toList();
    }

    static void print(Map<String, Long> rows) {
        say("%s", rows.entrySet().stream().map(e -> e.getKey() + " " + brl(e.getValue())).collect(Collectors.joining(" · ")));
    }
}
