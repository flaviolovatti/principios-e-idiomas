package principios.nullobject;

import static principios.common.Console.brl;
import static principios.common.Console.say;
import static principios.common.Console.section;
import static principios.common.Console.title;

import principios.common.Checks;
import principios.nullobject.Sample.CustomerData;
import principios.nullobject.Sample.OrderData;
import principios.nullobject.after.LenientStore;
import principios.nullobject.after.Metrics;
import principios.nullobject.before.Model;
import principios.nullobject.modern.Shop;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * Demo do Null Object no checkout da loja em 4 cenários.
 * Acompanhe a saída junto com docs/nivel-2/06-null-object.html.
 */
public class NullObjectDemo {

    public static void main(String[] args) {
        Locale.setDefault(Locale.forLanguageTag("pt-BR"));
        scenario1_before();
        scenario2_after();
        scenario3_wrongUse();
        scenario4_modern();
    }

    /** Resultado de rodar um caminho sobre vários pedidos. */
    record Run(List<Closed> closed, int refused, int npe, String firstNpe) {
        long total() { return closed.stream().mapToLong(Closed::totalCents).sum(); }
        long points() { return closed.stream().mapToLong(Closed::points).sum(); }
        long freightZero() { return closed.stream().filter(c -> c.freightCents() == 0).count(); }
    }

    static Run run(List<OrderData> orders, Function<OrderData, Closed> path) {
        List<Closed> out = new ArrayList<>();
        int refused = 0, npe = 0;
        String first = null;
        for (OrderData o : orders) {
            try {
                out.add(path.apply(o));
            } catch (NullPointerException e) {
                npe++;
                if (first == null) {
                    first = o.id() + " (" + o.customerId() + ")";
                }
            } catch (IllegalStateException e) {
                refused++;
            }
        }
        return new Run(out, refused, npe, first);
    }

    /** Um de cada: cliente na fidelidade, fora dela, visitante e cupom. */
    static final List<String> SHOWN = List.of("P-4001", "P-4003", "P-4004", "P-4005");

    static List<OrderData> rebuys() {
        return Sample.orders().stream().filter(o -> o.customerId() != null).toList();
    }

    static List<String> customerIds() {
        return Sample.customers().stream().map(CustomerData::id).toList();
    }

    static int members() {
        return (int) Sample.customers().stream().filter(CustomerData::member).count();
    }

    static void scenario1_before() {
        title("Cenário 1 — Antes: null para tudo o que pode faltar");
        int checks = principios.nullobject.before.Checkout.NULL_CHECKS
                + principios.nullobject.before.Receipt.NULL_CHECKS
                + principios.nullobject.before.ExpressCheckout.NULL_CHECKS
                + principios.nullobject.before.LoyaltyEmailJob.NULL_CHECKS;
        say("%d checagens de null em 4 classes (Checkout 5, Receipt 4, ExpressCheckout 2, LoyaltyEmailJob 1).", checks);

        section("Checkout do site: 200 pedidos");
        Model.Store store = new Model.Store();
        var checkout = new principios.nullobject.before.Checkout(store, new Model.Metrics());
        Run site = run(Sample.orders(), checkout::close);
        say("fechados: %d · recusados: %d (AM, sem transportadora) · NPE: %d", site.closed().size(), site.refused(), site.npe());
        say("faturado: %s · pontos creditados: %d", brl(site.total()), site.points());
        site.closed().stream().filter(c -> SHOWN.contains(c.id())).forEach(c -> say("  %s  %s", c.id(), c.receipt()));
        say("Está certo. Cada ausência tem o seu if, e todos foram lembrados.");
        Checks.equal(List.of(192, 8, 0), List.of(site.closed().size(), site.refused(), site.npe()), "antes: o site fecha 192, recusa 8 do AM e não dá NPE");
        Checks.equal(List.of(5_459_708L, 26_144L), List.of(site.total(), site.points()), "antes: R$ 54.597,08 faturados e 26144 pontos");

        section("Recompra em 1 clique (app): os 150 pedidos de cliente logado");
        var express = new principios.nullobject.before.ExpressCheckout(new Model.Store());
        List<OrderData> rebuys = rebuys();
        Run app = run(rebuys, express::rebuy);
        say("fechados: %d · recusados: %d · 💥 NullPointerException: %d (%d%% das recompras)",
                app.closed().size(), app.refused(), app.npe(), Math.round(100.0 * app.npe() / rebuys.size()));
        say("💥 primeiro: %s — c.loyalty().pointsFor(total), cliente fora do programa de fidelidade.", app.firstNpe());
        Checks.equal(List.of(93, 6, 51), List.of(app.closed().size(), app.refused(), app.npe()), "antes: a recompra dá 51 NPE em 150 pedidos");
        Checks.equal("P-4003 (C-3)", app.firstNpe(), "antes: o primeiro NPE é o cliente fora da fidelidade P-4003");
        say("O app copiou o checkout e lembrou de 2 dos 3 checks: o do cupom e o da transportadora.");

        section("E-mail mensal da fidelidade: os 37 clientes");
        List<String> mails = new principios.nullobject.before.LoyaltyEmailJob(new Model.Store()).run(customerIds());
        long invites = mails.stream().filter(m -> m.contains("convite")).count();
        say("convites: %d · saldos: %d", invites, mails.size() - invites);
        say("💥 %d dos %d convites foram para quem já participa: o find leve devolve loyalty null, que aqui quer dizer",
                members(), invites);
        say("   \"não carregado\", e o job leu como \"não participa\". O mesmo null com dois significados.");
        Checks.equal((long) Sample.CUSTOMERS, invites, "antes: o find leve faz todo cliente receber convite");
        Checks.equal(24, members(), "antes: 24 convites vão para quem já participa");
    }

    static void scenario2_after() {
        title("Cenário 2 — Depois: objetos nulos para as ausências legítimas");
        say("0 checagens de null nos chamadores: Coupon.NONE, Customer.guest(), Loyalty.NONE, Metrics.NOOP.");

        section("Checkout do site: os mesmos 200 pedidos");
        var store = new principios.nullobject.after.Store();
        Metrics.Counter counter = new Metrics.Counter();
        Run site = run(Sample.orders(), new principios.nullobject.after.Checkout(store, counter)::close);
        Run before = run(Sample.orders(), new principios.nullobject.before.Checkout(new Model.Store(), null)::close);
        say("fechados: %d · recusados: %d · faturado: %s · pontos: %d", site.closed().size(), site.refused(), brl(site.total()), site.points());
        say("igual ao antes, pedido a pedido: %s", site.closed().equals(before.closed()));
        Checks.equal(before.closed(), site.closed(), "depois = antes no checkout do site, pedido a pedido");
        Checks.equal(List.of(8, 0), List.of(site.refused(), site.npe()), "depois: recusa os 8 do AM e não dá NPE");
        Checks.equal(site.closed().size(), counter.closed(), "depois: a métrica conta cada pedido fechado");
        site.closed().stream().filter(c -> SHOWN.contains(c.id())).forEach(c -> say("  %s  %s", c.id(), c.receipt()));

        section("Recompra em 1 clique: os mesmos 150 pedidos");
        Run app = run(rebuys(), new principios.nullobject.after.ExpressCheckout(new principios.nullobject.after.Store())::rebuy);
        say("fechados: %d · recusados: %d · NullPointerException: %d", app.closed().size(), app.refused(), app.npe());
        Checks.equal(List.of(144, 6, 0), List.of(app.closed().size(), app.refused(), app.npe()), "depois: a recompra fecha 144, recusa 6 e não dá NPE");
        Run appBefore = run(rebuys(), new principios.nullobject.before.ExpressCheckout(new Model.Store())::rebuy);
        Checks.that(app.closed().containsAll(appBefore.closed()), "depois = antes nas recompras que o antes conseguia fechar");
        List<String> closedBefore = appBefore.closed().stream().map(Closed::id).toList();
        List<Closed> wereNpe = app.closed().stream().filter(c -> !closedBefore.contains(c.id())).toList();
        Checks.equal(51, wereNpe.size(), "depois: as 51 recompras que davam NPE fecham");
        Checks.that(wereNpe.stream().allMatch(c -> c.points() == 0 && !c.receipt().contains("pontos")),
                "depois: Loyalty.NONE dá 0 pontos e nenhuma linha no comprovante");
        say("Quem não participa recebe Loyalty.NONE: 0 pontos e nenhuma linha no comprovante. Não há check para esquecer.");

        section("E-mail da fidelidade com o find leve");
        var s2 = new principios.nullobject.after.Store();
        boolean failedLoud = false;
        try {
            new principios.nullobject.after.LoyaltyEmailJob(s2::findCustomerLight).run(customerIds());
        } catch (IllegalStateException e) {
            failedLoud = true;
            say("💥 no primeiro cliente: %s", e.getMessage());
        }
        Checks.that(failedLoud, "depois: fidelidade não carregada falha alto em vez de virar convite");
        say("\"Não carregado\" deixou de ser null: é o NOT_LOADED, que falha alto no teste, antes do e-mail sair.");
        List<String> mails = new principios.nullobject.after.LoyaltyEmailJob(s2::findCustomer).run(customerIds());
        long invites = mails.stream().filter(m -> m.contains("convite")).count();
        say("com findCustomer: saldos %d · convites %d (os %d de fora do programa)", mails.size() - invites, invites, Sample.CUSTOMERS - members());
        Checks.equal(List.of((long) members(), (long) (Sample.CUSTOMERS - members())), List.of(mails.size() - invites, invites),
                "depois: saldo para quem participa, convite só para quem está fora");

        section("Teste do checkout com Metrics.NOOP");
        var t = new principios.nullobject.after.Checkout(new principios.nullobject.after.Store(), Metrics.NOOP);
        Closed first = t.close(Sample.orders().get(0));
        say("%s", first.receipt());
        Checks.equal(site.closed().get(0), first, "depois: com Metrics.NOOP o pedido fecha igual");
        Checks.equal(0, Metrics.NOOP.closed(), "depois: Metrics.NOOP não conta nada");
        say("O teste não precisa de if (metrics != null) no código de produção para não contar nada.");
    }

    static void scenario3_wrongUse() {
        title("Cenário 3 — Uso errado: um objeto nulo que esconde um erro");
        section("LenientStore: região sem transportadora vira NoCarrier, frete R$ 0,00");
        Run lenient = run(Sample.orders(), new principios.nullobject.after.Checkout(new LenientStore(), Metrics.NOOP)::close);
        long am = lenient.freightZero();
        say("fechados: %d · recusados: %d", lenient.closed().size(), lenient.refused());
        lenient.closed().stream().filter(c -> c.freightCents() == 0).limit(2).forEach(c -> say("  %s  frete %s  %s", c.id(), brl(c.freightCents()), c.receipt()));
        Checks.equal(List.of(200, 0, 8L), List.of(lenient.closed().size(), lenient.refused(), am), "uso errado: os 8 pedidos do AM passam com frete zero");
        say("💥 %d pedidos para o AM aceitos com frete grátis. Courier avulso a %s cada: %s de prejuízo,",
                am, brl(Sample.MANUAL_SHIPPING_CENTS), brl(am * Sample.MANUAL_SHIPPING_CENTS));
        say("   e nenhum alerta: o checkout não tinha mais como saber que algo faltou.");

        section("Store: a mesma ausência falha alto");
        Run strict = run(Sample.orders(), new principios.nullobject.after.Checkout(new principios.nullobject.after.Store(), Metrics.NOOP)::close);
        boolean amRefused = false;
        try {
            new principios.nullobject.after.Store().carrierFor("AM");
        } catch (IllegalStateException e) {
            amRefused = true;
            say("carrierFor(\"AM\") → %s", e.getMessage());
        }
        say("fechados: %d · recusados: %d, e o cliente vê o motivo na tela.", strict.closed().size(), strict.refused());
        Checks.that(amRefused, "Store: região sem transportadora lança");
        Checks.equal(List.of(192, 8), List.of(strict.closed().size(), strict.refused()), "Store: os 8 do AM são recusados");
        Checks.that(lenient.closed().containsAll(strict.closed()), "LenientStore só muda os pedidos do AM");

        section("A regra");
        say("%-30s %-28s %s", "ausência", "comportamento neutro?", "forma");
        say("%-30s %-28s %s", "pedido sem cupom", "sim: desconto zero", "Coupon.NONE");
        say("%-30s %-28s %s", "cliente fora da fidelidade", "sim: zero pontos", "Loyalty.NONE");
        say("%-30s %-28s %s", "métrica num teste", "sim: não contar", "Metrics.NOOP");
        say("%-30s %-28s %s", "fidelidade não carregada", "não: é bug de quem chamou", "NOT_LOADED, que lança");
        say("%-30s %-28s %s", "região sem transportadora", "não: não existe frete zero", "exceção, ou Result (40)");
    }

    static void scenario4_modern() {
        title("Cenário 4 — Moderno: o caso vazio como record, Optional no retorno, lambda que não faz nada");
        var shop = new Shop.Store();
        Run modern = run(Sample.orders(), new Shop.Checkout(shop, Shop.NOOP)::close);
        Run classic = run(Sample.orders(), new principios.nullobject.after.Checkout(new principios.nullobject.after.Store(), Metrics.NOOP)::close);
        say("fechados: %d · recusados: %d · faturado: %s · pontos: %d", modern.closed().size(), modern.refused(), brl(modern.total()), modern.points());
        say("igual ao clássico, pedido a pedido: %s", modern.closed().equals(classic.closed()));
        Checks.equal(classic.closed(), modern.closed(), "moderno = clássico, pedido a pedido");
        Checks.equal(List.of(8, 0), List.of(modern.refused(), modern.npe()), "moderno: recusa os 8 do AM e não dá NPE");
        modern.closed().stream().filter(c -> SHOWN.contains(c.id())).forEach(c -> say("  %s  %s", c.id(), c.receipt()));

        section("O caso vazio no switch");
        for (Shop.Discount d : List.of(Shop.NO_DISCOUNT, new Shop.Percent("DEZ", 10), new Shop.Fixed("VINTE", 2_000))) {
            say("%-30s → desconto em R$ 150,00: %s", d, brl(Shop.discountCents(d, 15_000)));
        }
        Checks.equal(List.of(0L, 1_500L, 2_000L), List.of(Shop.discountCents(Shop.NO_DISCOUNT, 15_000),
                Shop.discountCents(new Shop.Percent("DEZ", 10), 15_000), Shop.discountCents(new Shop.Fixed("VINTE", 2_000), 15_000)),
                "moderno: sem desconto dá zero; DEZ dá R$ 15,00 e VINTE R$ 20,00");
        say("Tire o 'case None' e o switch não compila: a ausência é um caso que alguém precisa decidir.");

        section("Optional onde a resposta pode não existir");
        say("store.customer(null)   → %s → membership: %s", shop.customer(null),
                shop.customer(null).map(Shop.Customer::membership).orElse(Shop.NON_MEMBER));
        say("store.rate(\"AM\")       → %s → orElseThrow: recusado com motivo", shop.rate("AM"));
        Checks.that(shop.customer(null).isEmpty() && shop.rate("AM").isEmpty(), "moderno: visitante e AM voltam Optional vazio");
        say("Optional só no retorno: como campo ou parâmetro, ele vira um terceiro estado (null, vazio, presente).");

        section("null × Null Object × Optional × caso selado");
        say("%-14s %-30s %-28s %s", "forma", "quem decide o que fazer", "esquecer é possível?", "bom para");
        say("%-14s %-30s %-28s %s", "null", "cada chamador, com um if", "sim, e explode depois", "nada (no domínio)");
        say("%-14s %-30s %-28s %s", "Null Object", "o objeto, uma vez", "não: não há o que lembrar", "ausência com neutro");
        say("%-14s %-30s %-28s %s", "Optional", "o chamador, no retorno", "não: o tipo avisa", "busca que pode falhar");
        say("%-14s %-30s %-28s %s", "caso selado", "o switch, de forma exaustiva", "não: não compila", "variantes do domínio");
    }
}
