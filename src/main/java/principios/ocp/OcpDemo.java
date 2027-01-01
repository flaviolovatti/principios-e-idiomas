package principios.ocp;

import static principios.common.Console.brl;
import static principios.common.Console.say;
import static principios.common.Console.section;
import static principios.common.Console.title;

import principios.ocp.after.DiscountEngine;
import principios.ocp.after.DiscountRule;
import principios.ocp.before.BannerText;
import principios.ocp.before.Campaign;
import principios.ocp.before.CampaignReport;
import principios.ocp.before.DiscountCalculator;
import principios.ocp.modern.CompileCheck;
import principios.ocp.modern.Promotions;
import principios.ocp.modern.RuleConfig;
import principios.common.Checks;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * Demo do Open/Closed com o motor de descontos do checkout em 4 cenários.
 * Acompanhe a saída junto com docs/nivel-1/02-ocp.html.
 */
public class OcpDemo {

    public static void main(String[] args) {
        Locale.setDefault(Locale.forLanguageTag("pt-BR"));
        scenario1_before();
        scenario2_after();
        scenario3_sealed();
        scenario4_data();
    }

    static void scenario1_before() {
        title("Cenário 1 — Antes: o switch que cresce a cada Black Friday");
        DiscountCalculator calc = new DiscountCalculator();

        section("Campanhas de sempre: 10% em eletrônicos, leve 3 pague 2 em moda, R$ 30 acima de R$ 400, frete grátis acima de R$ 299");
        Function<Cart, Quote> regularBefore = c -> calc.quote(c, principios.ocp.before.Campaigns.regular());
        table(regularBefore, Sample.EXPECTED_V1);
        Checks.equal(List.of(), wrong(regularBefore, Sample.EXPECTED_V1), "antes: as campanhas de sempre batem com o esperado");

        section("A Black Friday entra no meio do switch (case PROGRESSIVE) e esquece o break");
        long lost = table(c -> calc.quote(c, principios.ocp.before.Campaigns.blackFriday()), Sample.EXPECTED_BLACK_FRIDAY);
        say("💥 O case PROGRESSIVE cai no FREE_SHIPPING com minCents = 0: frete grátis para todo mundo.");
        say("💥 %s de frete dado de graça em 2 dos 5 pedidos (a caneca de R$ 39,90 inclusive).", brl(lost));
        Checks.equal(List.of("P-501", "P-504"), wrong(c -> calc.quote(c, principios.ocp.before.Campaigns.blackFriday()),
                Sample.EXPECTED_BLACK_FRIDAY), "antes: o case sem break dá frete grátis a P-501 e P-504");
        Checks.equal(3_980L, lost, "antes: R$ 39,80 de frete perdido na Black Friday");

        section("Os outros switches sobre o mesmo tipo");
        Campaign progressive = principios.ocp.before.Campaigns.blackFriday().get(2);
        say("CampaignReport.label(PROGRESSIVE) → %s   (este foi lembrado)", CampaignReport.label(progressive));
        boolean bannerFailed = false;
        try {
            say("BannerText.of(PROGRESSIVE) → %s", BannerText.of(progressive));
        } catch (IllegalArgumentException e) {
            bannerFailed = true;
            say("💥 BannerText.of(PROGRESSIVE) → %s: a home cai na abertura da Black Friday.", e.getMessage());
        }
        Checks.that(bannerFailed, "antes: o switch esquecido do banner falha em execução");
        say("Para uma campanha nova: 3 arquivos editados (Campaign, DiscountCalculator, CampaignReport) e 1 esquecido (BannerText).");

        section("A suíte antiga depois da edição");
        List<OldTests.Result> old = OldTests.run(c -> calc.quote(c, principios.ocp.before.Campaigns.regular()));
        Checks.equal((long) old.size(), OldTests.passed(old), "antes: a suíte antiga não pega o bug da campanha nova");
        say("%d de %d verdes. Nenhum teste antigo tem a campanha nova, e o bug só aparece com ela.", OldTests.passed(old), old.size());
        say("Mesmo assim os 5 testes precisam ser revistos: todos passam pelo método que foi editado.");
    }

    static void scenario2_after() {
        title("Cenário 2 — Depois: uma classe por campanha e um motor que não muda");
        DiscountEngine regular = new DiscountEngine(principios.ocp.after.Campaigns.regular());
        DiscountEngine blackFriday = new DiscountEngine(principios.ocp.after.Campaigns.blackFriday());

        section("Campanhas de sempre");
        table(regular::quote, Sample.EXPECTED_V1);

        section("Black Friday: ProgressiveTiers.java (novo) + a lista blackFriday() no registro");
        table(blackFriday::quote, Sample.EXPECTED_BLACK_FRIDAY);
        Checks.equal(List.of(), wrong(regular::quote, Sample.EXPECTED_V1), "depois: as campanhas de sempre batem com o esperado");
        Checks.equal(List.of(), wrong(blackFriday::quote, Sample.EXPECTED_BLACK_FRIDAY), "depois: a Black Friday bate com o esperado");
        DiscountCalculator calc = new DiscountCalculator();
        checkSameQuotes(c -> calc.quote(c, principios.ocp.before.Campaigns.regular()), regular::quote,
                "depois = antes nas campanhas de sempre");
        Quote ntb = blackFriday.quote(Sample.carts().get(2));
        Checks.equal(calc.quote(Sample.carts().get(2), principios.ocp.before.Campaigns.blackFriday()).total(), ntb.total(),
                "depois = antes no P-503 da Black Friday, onde o antes acertava");
        say("P-503 em detalhe: %s", String.join(" · ", ntb.lines()));

        section("Banner e relatório vêm da própria regra");
        for (DiscountRule r : blackFriday.rules()) {
            say("%-18s %s", r.reportLabel(), r.banner());
        }
        Checks.equal(5, blackFriday.rules().size(), "depois: a Black Friday tem 5 regras, cada uma com banner");
        Checks.that(blackFriday.rules().stream().noneMatch(r -> r.banner().isBlank()), "depois: toda regra tem banner");
        say("banner() é abstrato na interface: uma campanha sem banner não compila.");

        section("O que mudou para a campanha entrar");
        say("1 arquivo novo (ProgressiveTiers), 1 lista nova no registro (Campaigns.blackFriday).");
        say("0 linhas alteradas em DiscountEngine, CategoryPercent, BuyThreePayTwo, FixedOffAbove e FreeShippingAbove.");
        List<OldTests.Result> old = OldTests.run(regular::quote);
        Checks.equal((long) old.size(), OldTests.passed(old), "depois: a suíte antiga continua verde");
        say("Suíte antiga: %d de %d verdes, sem precisar ser revista: o código que ela cobre não mudou.", OldTests.passed(old), old.size());
    }

    static void scenario3_sealed() {
        title("Cenário 3 — Moderno: hierarquia selada, fechada de propósito");
        section("Os mesmos totais, com records e switch exaustivo");
        table(c -> Promotions.quote(c, Promotions.blackFriday()), Sample.EXPECTED_BLACK_FRIDAY);
        DiscountEngine engine = new DiscountEngine(principios.ocp.after.Campaigns.blackFriday());
        checkSameQuotes(engine::quote, c -> Promotions.quote(c, Promotions.blackFriday()), "moderno = depois na Black Friday");

        section("Operação nova: o texto legal do e-mail de marketing");
        for (Promotions.Campaign c : Promotions.blackFriday()) {
            say("%-15s %s", Promotions.reportLabel(c), Promotions.legalText(c));
        }
        say("1 função nova (legalText), 0 records alterados.");
        int kinds = principios.ocp.after.Campaigns.blackFriday().size();
        Checks.equal(kinds, Promotions.blackFriday().size(), "moderno: as mesmas 5 campanhas do depois");
        say("No desenho com interface, a mesma operação é um método novo em DiscountRule e %d classes alteradas.", kinds);

        section("Tipo novo: o compilador lista o que falta");
        say("Progressive entra no permits, e o switch do banner não trata o caso:");
        var compileError = CompileCheck.firstError();
        say("💥 javac → %s", compileError.orElse("compilou (não deveria)"));
        Checks.that(compileError.isPresent(), "moderno: o tipo novo sem case no switch não compila");
        say("No antes, o mesmo esquecimento virou exceção em produção. Aqui não sai do build.");

        section("Expression problem: cada desenho escolhe o que fica barato");
        say("%-28s %-34s %s", "desenho", "adicionar um TIPO de campanha", "adicionar uma OPERAÇÃO");
        say("%-28s %-34s %s", "switch sobre String (antes)", "editar 3 switches; esquece 1", "1 switch novo");
        say("%-28s %-34s %s", "interface (depois)", "1 classe nova", "interface + " + kinds + " classes");
        say("%-28s %-34s %s", "sealed + switch (moderno)", "editar cada switch; o javac lista", "1 função nova");
    }

    static void scenario4_data() {
        title("Cenário 4 — Campanhas como dados, e onde o OCP não alcança");
        section("Dia das Mães sem compilar nada: uma linha na configuração");
        List<String> config = List.of(
                "percent categoria=ELETRONICOS pct=10",
                "percent categoria=CASA pct=15",
                "frete minimo=299");
        List<Promotions.Campaign> mothersDay = RuleConfig.parse(config);
        config.forEach(l -> say("  %s", l));
        Quote mug = Promotions.quote(Sample.carts().get(3), mothersDay);
        say("P-504 (caneca R$ 39,90): %s → total %s", String.join(" · ", mug.lines()), brl(mug.total()));
        Checks.equal(4_882L, mug.total(), "dados: 15% em CASA na caneca dá R$ 48,82");
        Quote bf = Promotions.quote(Sample.carts().get(2), RuleConfig.parse(List.of(
                "percent categoria=ELETRONICOS pct=10", "progressivo faixas=500:5,1000:10", "fixo minimo=400 valor=30", "frete minimo=299")));
        say("P-503 com a Black Friday vinda da configuração: total %s (o mesmo do código)", brl(bf.total()));
        Checks.equal(Promotions.quote(Sample.carts().get(2), Promotions.blackFriday()), bf, "dados = código na Black Friday do P-503");

        section("Comportamento novo continua sendo código");
        boolean unknown = false;
        try {
            RuleConfig.parse(List.of("cashback pct=5"));
        } catch (IllegalArgumentException e) {
            unknown = true;
            say("💥 %s", e.getMessage());
        }
        Checks.that(unknown, "dados: tipo de desconto desconhecido é recusado");
        say("Dados abrem para instâncias e combinações. Um tipo de desconto novo ainda pede um record e um parser.");

        section("Mudança fora do eixo previsto: a nota fiscal pede o desconto rateado por item");
        int kinds = principios.ocp.after.Campaigns.blackFriday().size();
        say("Cada campanha precisa devolver quanto tirou de cada item, e não só do pedido.");
        say("antes: os %d cases do switch · depois: Adjustment + %d classes · moderno: os %d cases de orderOff", kinds, kinds, kinds);
        say("O OCP protege o eixo de mudança que você previu (campanha nova). Para os outros, todo desenho paga.");
    }

    /** Os pedidos cujo total difere do esperado, sem imprimir nada. */
    private static List<String> wrong(Function<Cart, Quote> pricing, Map<String, Long> expected) {
        return Sample.carts().stream().filter(c -> pricing.apply(c).total() != expected.get(c.id())).map(Cart::id).toList();
    }

    /** Subtotal, desconto, frete e total iguais nos dois desenhos, pedido a pedido. */
    private static void checkSameQuotes(Function<Cart, Quote> a, Function<Cart, Quote> b, String message) {
        for (Cart c : Sample.carts()) {
            Quote qa = a.apply(c);
            Quote qb = b.apply(c);
            Checks.equal(List.of(qa.subtotal(), qa.discount(), qa.shipping(), qa.total()),
                    List.of(qb.subtotal(), qb.discount(), qb.shipping(), qb.total()), message + " (" + c.id() + ")");
        }
    }

    /** Imprime os cinco pedidos e devolve quanto o desenho cobrou a menos do que o esperado. */
    private static long table(Function<Cart, Quote> pricing, Map<String, Long> expected) {
        say("%-7s %-22s %12s %12s %10s %12s  %s", "pedido", "itens", "subtotal", "desconto", "frete", "total", "esperado");
        long lost = 0;
        for (Cart c : Sample.carts()) {
            Quote q = pricing.apply(c);
            long exp = expected.get(c.id());
            boolean ok = q.total() == exp;
            lost += Math.max(0, exp - q.total());
            say("%-7s %-22s %12s %12s %10s %12s  %s", c.id(), c.label(), brl(q.subtotal()), "-" + brl(q.discount()),
                    brl(q.shipping()), brl(q.total()), ok ? "✓" : "💥 " + brl(exp));
        }
        return lost;
    }
}
