package principios.dip;

import static principios.common.Console.brl;
import static principios.common.Console.say;
import static principios.common.Console.section;
import static principios.common.Console.title;

import principios.common.Checks;
import principios.dip.after.CompositionRoot;
import principios.dip.after.domain.ShippingPolicy;
import principios.dip.after.domain.ShippingQuotes;
import principios.dip.after.infra.CorreiosQuotes;
import principios.dip.after.testing.ShippingPolicyChecks;
import principios.dip.before.ShippingPromise;
import principios.dip.before.ShippingPromiseChecks;
import principios.dip.before.ShippingPromiseJadlog;
import principios.dip.modern.Shipping;
import principios.dip.modern.Shipping.Deps;
import principios.dip.modern.Shipping.Quotes;

import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Demo do DIP com a regra de prazo e frete do checkout em 4 cenários.
 * Acompanhe a saída junto com docs/nivel-1/05-dip.html.
 */
public class DipDemo {

    /** A promessa do ShippingPromise (Correios) no cenário 2, para comparar com o depois. */
    private static Promise beforeCorreios;

    public static void main(String[] args) {
        Locale.setDefault(Locale.forLanguageTag("pt-BR"));
        scenario1_testsDependOnTheWorld();
        scenario2_swapCarrier();
        scenario3_after();
        scenario4_modern();
    }

    static void fresh() {
        CorreiosHttpClient.resetCounter();
        Network.reset();
        ServerClock.setTime(LocalTime.of(10, 0));
    }

    static void scenario1_testsDependOnTheWorld() {
        title("Cenário 1 — Antes: os testes dependem da hora e dos Correios");
        fresh();
        say("A regra: pago antes das 14 h sai hoje; a partir de R$ 299 frete grátis; Correios fora do ar → tabela fixa (%s).",
                brl(Config.FIXED_TABLE_CENTS));
        ServerClock.setTime(LocalTime.of(13, 59));
        List<Check> run1 = ShippingPromiseChecks.run();
        long ms1 = Network.elapsedMs();
        Network.reset();
        ServerClock.setTime(LocalTime.of(14, 1));
        List<Check> run2 = ShippingPromiseChecks.run();
        long ms2 = Network.elapsedMs();
        section("O mesmo código, o CI rodando às 13:59 e às 14:01");
        table(run1, run2, "13:59", "14:01");
        say("latência: %,d ms na primeira rodada, %,d ms na segunda; %d requisições aos Correios de verdade",
                ms1, ms2, CorreiosHttpClient.requests());
        Checks.that(ok(run1, ShippingPromiseChecks.TODAY) && !ok(run2, ShippingPromiseChecks.TODAY),
                "antes: \"sai hoje\" passa às 13:59 e falha às 14:01");
        Checks.that(!ok(run1, ShippingPromiseChecks.FALLBACK) && ok(run2, ShippingPromiseChecks.FALLBACK),
                "antes: o fallback só passa quando a 4ª requisição estoura o timeout");
        Checks.that(ok(run1, ShippingPromiseChecks.FREE) && ok(run2, ShippingPromiseChecks.FREE), "antes: frete grátis passa nas duas rodadas");
        Checks.equal(4, CorreiosHttpClient.requests(), "antes: os testes fazem 4 requisições aos Correios de verdade");
        say("💥 \"%s\" passou às 13:59 e falhou às 14:01, sem nenhuma linha mudar.", ShippingPromiseChecks.TODAY);
        say("💥 \"%s\" falhou na 1ª rodada e passou na 2ª por sorte:", ShippingPromiseChecks.FALLBACK);
        say("   a 4ª requisição estourou o timeout de 3 s. O teste não tem como derrubar os Correios.");
        say("💥 \"%s\" só passa porque o teste sabe a tabela dos Correios (R$ 33,30).", ShippingPromiseChecks.QUOTED);
    }

    static void scenario2_swapCarrier() {
        title("Cenário 2 — Antes: trocar de transportadora é copiar a regra");
        fresh();
        Promise correios = new ShippingPromise().promise(Cart.SP_250);
        Promise jadlog = new ShippingPromiseJadlog().promise(Cart.SP_250);
        beforeCorreios = correios;
        say("carrinho de %s às 10:00", brl(Cart.SP_250.totalCents()));
        Checks.equal(List.of("Correios", 3_330L), List.of(correios.source(), correios.freightCents()), "antes: Correios cobra R$ 33,30 em R$ 250");
        Checks.equal(List.of("frete grátis", 0L), List.of(jadlog.source(), jadlog.freightCents()), "antes: a cópia Jadlog dá frete grátis em R$ 250 (regra velha)");
        say("ShippingPromise (Correios)      → %s, frete %s", correios.source(), brl(correios.freightCents()));
        say("ShippingPromiseJadlog (cópia)   → %s, frete %s", jadlog.source(), brl(jadlog.freightCents()));
        say("💥 A cópia é de quando o frete grátis começava em R$ 199: pela Jadlog, R$ 250 sai de graça.");
        say("   A regra de negócio mudou num lugar e não no outro, porque a regra dependia do cliente HTTP.");
        int params = ShippingPromise.class.getConstructors()[0].getParameterCount();
        Checks.equal(0, params, "antes: as dependências ficam escondidas, construtor sem parâmetros");
        say("construtor de ShippingPromise: %d parâmetros. Relógio, Correios e Config estão escondidos dentro de promise().", params);
        say("Para usar a Jadlog foi preciso editar a classe da regra: import, new, a chamada e a conversão de \"32,90\".");
    }

    static void scenario3_after() {
        title("Cenário 3 — Depois: a regra depende de abstrações que ela mesma declara");
        fresh();
        ServerClock.setTime(LocalTime.of(13, 59));
        ShippingPolicyChecks.Result r1 = ShippingPolicyChecks.run();
        ServerClock.setTime(LocalTime.of(14, 1));
        ShippingPolicyChecks.Result r2 = ShippingPolicyChecks.run();
        section("Os mesmos testes, com Clock.fixed(13:00) e FakeQuotes");
        table(r1.checks(), r2.checks(), "13:59", "14:01");
        say("latência: %,d ms; %d requisições aos Correios; %d chamadas ao fake por rodada",
                Network.elapsedMs(), CorreiosHttpClient.requests(), r1.fakeCalls());
        Checks.that(r1.checks().stream().allMatch(Check::ok) && r2.checks().stream().allMatch(Check::ok),
                "depois: os 4 testes passam às 13:59 e às 14:01");
        Checks.equal(r1.checks(), r2.checks(), "depois: o resultado dos testes não depende da hora do CI");
        Checks.equal(0, CorreiosHttpClient.requests(), "depois: os testes não chamam os Correios");
        Checks.equal(0L, Network.elapsedMs(), "depois: os testes não gastam latência de rede");
        Checks.equal(2, r1.fakeCalls(), "depois: 2 chamadas ao fake por rodada");
        say("O fallback agora é testado: FakeQuotes.down() derruba a transportadora quando o teste quer.");

        section("Trocar de transportadora: uma linha na composition root");
        fresh();
        List<Promise> built = new java.util.ArrayList<>();
        for (String carrier : List.of("correios", "jadlog")) {
            long t0 = Network.elapsedMs();
            Promise p = CompositionRoot.build(carrier).promise(Cart.SP_250);
            built.add(p);
            say("build(\"%s\")%s → %s, frete %s, %s, %,d ms", carrier, carrier.equals("jadlog") ? "  " : "", p.source(),
                    brl(p.freightCents()), p.today() ? "sai hoje" : "sai amanhã", Network.elapsedMs() - t0);
        }
        say("A mesma ShippingPolicy nas duas: R$ 250 paga frete com qualquer transportadora.");
        Checks.equal(beforeCorreios, built.get(0), "depois = antes na promessa dos Correios para R$ 250 às 10:00");
        Checks.equal(List.of("Jadlog", 3_290L, true), List.of(built.get(1).source(), built.get(1).freightCents(), built.get(1).today()),
                "depois: pela Jadlog, R$ 250 paga R$ 32,90 (a mesma regra de frete grátis)");

        section("Para onde apontam as dependências");
        say("ShippingPolicy(%s)", Arrays.stream(ShippingPolicy.class.getConstructors()[0].getParameterTypes())
                .map(Class::getName).collect(Collectors.joining(", ")));
        say("CorreiosQuotes implements %s", Arrays.stream(CorreiosQuotes.class.getInterfaces())
                .map(Class::getName).collect(Collectors.joining(", ")));
        Checks.equal(List.of(java.time.Clock.class, ShippingQuotes.class), List.of(ShippingPolicy.class.getConstructors()[0].getParameterTypes()),
                "depois: a regra recebe só Clock e a abstração ShippingQuotes do domínio");
        Checks.that(List.of(CorreiosQuotes.class.getInterfaces()).contains(ShippingQuotes.class), "depois: CorreiosQuotes implementa a interface do domínio");
        say("O domínio não importa nada de infra; a infra importa a interface do domínio.");
        say("Em tempo de execução a regra chama os Correios; no código-fonte, os Correios dependem da regra.");
    }

    static void scenario4_modern() {
        title("Cenário 4 — Moderno: a dependência é uma função, a cotação é selada");
        fresh();
        section("Testes com lambdas");
        Deps up = new Deps(ServerClock.at(LocalTime.of(13, 0)), req -> new Shipping.Quoted(2_500, "fake"));
        Deps down = new Deps(ServerClock.at(LocalTime.of(13, 0)), req -> new Shipping.Unavailable("fake", "forçado"));
        Deps late = new Deps(ServerClock.at(LocalTime.of(14, 30)), up.quotes());
        check("pago às 13 h sai hoje", Shipping.promise(up, Cart.SP_350).today());
        check("pago às 14 h 30 sai amanhã", !Shipping.promise(late, Cart.SP_350).today());
        check("acima de R$ 299 tem frete grátis", Shipping.promise(up, Cart.SP_350).freightCents() == 0);
        check("abaixo de R$ 299 cobra a cotação", Shipping.promise(up, Cart.SP_120).freightCents() == 2_500);
        Promise fb = Shipping.promise(down, Cart.SP_120);
        check("transportadora fora do ar usa a tabela fixa (" + brl(fb.freightCents()) + ")", fb.source().equals("tabela fixa"));
        Checks.equal(Config.FIXED_TABLE_CENTS, fb.freightCents(), "moderno: fallback cobra a tabela fixa");
        Checks.equal(0L, Network.elapsedMs(), "moderno: os testes com lambdas não gastam rede");
        say("latência: %,d ms. O relógio das 14 h 30 é outro Clock.fixed, não uma espera até a tarde.", Network.elapsedMs());

        section("Composição que a função permite: a mais barata de duas");
        Promise p = Shipping.promise(Shipping.production("mais-barata"), Cart.SP_250);
        say("production(\"mais-barata\") com R$ 250 → %s, %s, %,d ms (Correios R$ 33,30 × Jadlog R$ 32,90)",
                p.source(), brl(p.freightCents()), Network.elapsedMs());
        Quotes correiosDown = req -> new Shipping.Unavailable("Correios", "timeout");
        Promise p2 = Shipping.promise(new Deps(ServerClock.at(LocalTime.of(10, 0)),
                Shipping.cheapest(correiosDown, Shipping.jadlog(new JadlogApi("teste")))), Cart.SP_250);
        say("cheapest(Correios fora do ar, Jadlog) → %s, %s", p2.source(), brl(p2.freightCents()));
        Checks.equal(List.of("Jadlog", 3_290L), List.of(p.source(), p.freightCents()), "moderno: a mais barata entre Correios e Jadlog é a Jadlog");
        Checks.equal(List.of("Jadlog", 3_290L), List.of(p2.source(), p2.freightCents()), "moderno: com os Correios fora do ar, cheapest usa a Jadlog");
        say("O switch sobre Quoted | Unavailable é exaustivo: um terceiro resultado não compila até ser tratado.");
        say("Nenhum contêiner: Deps é um record, e production() é a composition root escrita à mão.");
    }

    private static void table(List<Check> a, List<Check> b, String ha, String hb) {
        say("%-46s %-16s %s", "verificação", ha, hb);
        for (int i = 0; i < a.size(); i++) {
            say("%-46s %-16s %s", a.get(i).name(), cell(a.get(i)), cell(b.get(i)));
        }
    }

    private static String cell(Check c) {
        return (c.ok() ? "✓ " : "✗ ") + c.detail();
    }

    private static void check(String name, boolean ok) {
        say("%s %s", ok ? "✓" : "✗", name);
        Checks.that(ok, "moderno: " + name);
    }

    private static boolean ok(List<Check> checks, String name) {
        return checks.stream().filter(c -> c.name().equals(name)).findFirst().orElseThrow().ok();
    }
}
