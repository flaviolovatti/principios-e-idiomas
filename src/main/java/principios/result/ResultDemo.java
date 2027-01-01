package principios.result;

import static principios.common.Console.brl;
import static principios.common.Console.say;
import static principios.common.Console.section;
import static principios.common.Console.title;

import principios.common.Checks;
import principios.result.after.CardPayments;
import principios.result.before.CheckoutController;
import principios.result.before.CheckoutService;
import principios.result.before.OneClickCheckout;
import principios.result.modern.Checkout;
import principios.result.modern.CompileCheck;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Demo do Result (Either) com a finalização de compra em 4 cenários.
 * Acompanhe a saída junto com docs/nivel-2/07-result.html.
 */
public class ResultDemo {

    public static void main(String[] args) {
        Locale.setDefault(Locale.forLanguageTag("pt-BR"));
        scenario1_exceptionsAsControlFlow();
        scenario2_firstErrorOnly();
        scenario3_after();
        scenario4_modern();
    }

    /** Exceções criadas para erros esperados nos cenários 1 e 2 (a de infraestrutura fica de fora). */
    static int expectedExceptions;
    static int frames;

    /** As mensagens 400 do cenário 2, uma por envio, para comparar com o 422 do depois. */
    static final List<String> firstErrorBodies = new ArrayList<>();

    /** As respostas do depois no cenário 3, para comparar com o moderno. */
    static final List<Response> classicResponses = new ArrayList<>();

    static int chain(Throwable e) {
        int n = 0;
        for (Throwable t = e; t != null; t = t.getCause()) {
            n++;
        }
        return n;
    }

    static void scenario1_exceptionsAsControlFlow() {
        title("Cenário 1 — Antes: exceção para tudo, e um catch (Exception) que decide a resposta");
        Inventory inv = Sample.inventory();
        CardGateway gw = new CardGateway();
        CheckoutController site = new CheckoutController(new CheckoutService(inv, gw));
        List<Response> panel = new ArrayList<>();

        section("A cliente com saldo insuficiente (cartão final 0002), teclado + mouse = " + brl(Sample.total(Sample.cart(Sample.GOOD_CARD).lines())));
        for (int i = 1; i <= 3; i++) {
            Response r = site.submit(Sample.cart(Sample.POOR_CARD));
            panel.add(r);
            expectedExceptions += chain(site.lastError());
            frames = site.framesToController();
            say("tentativa %d → %s", i, r);
        }
        say("💥 A mensagem manda tentar de novo, e ela tenta: %d cobranças no gateway, %d recusas.", gw.attempts(), gw.declines(Sample.POOR_CARD));
        say("💥 Depois da 3ª recusa o antifraude bloqueou o cartão: %s.", gw.blocked(Sample.POOR_CARD) ? "bloqueado" : "livre");
        say("💥 %d unidades presas no estoque: cada tentativa reservou teclado e mouse, e ninguém liberou.", inv.held());
        Checks.that(panel.stream().allMatch(p -> p.status() == 500), "antes: cartão recusado vira 500");
        Checks.equal(List.of(3, 3), List.of(gw.attempts(), gw.declines(Sample.POOR_CARD)), "antes: a cliente tenta 3 vezes, 3 recusas");
        Checks.that(gw.blocked(Sample.POOR_CARD), "antes: o antifraude bloqueia o cartão na 3ª recusa");
        Checks.equal(6, inv.held(), "antes: 6 unidades ficam presas no estoque");

        section("Um monitor esgotado e, depois, o banco de estoque fora do ar");
        Response out = site.submit(Sample.monitor());
        panel.add(out);
        expectedExceptions += chain(site.lastError());
        say("SKU-MON (0 em estoque) → %s", out);
        inv.setDown(true);
        Response infra = site.submit(Sample.cart(Sample.GOOD_CARD));
        panel.add(infra);
        inv.setDown(false);
        say("estoque fora do ar       → %s", infra);

        section("O painel de erros do dia");
        long s5 = panel.stream().filter(Response::serverError).count();
        Checks.equal(5L, s5, "antes: as 5 respostas são 500, inclusive as de negócio");
        Checks.equal(infra.body(), out.body(), "antes: esgotado e falha real têm a mesma mensagem");
        say("%d respostas 500: 3 cartões recusados, 1 item esgotado e 1 falha de verdade.", s5);
        say("💥 O alerta de 5xx dispara por uma cliente sem saldo; a falha real se perde no meio, com a mesma mensagem.");

        section("A compra em 1 clique do app, com o mesmo cartão sem saldo");
        Inventory inv2 = Sample.inventory();
        OneClickCheckout app = new OneClickCheckout(inv2, new CardGateway());
        String appResult = app.buy(Sample.cart(Sample.POOR_CARD));
        say("app → %s", appResult);
        say("log: %s", app.lastWarning());
        say("💥 O catch (Exception) engoliu a recusa: o pedido fica parado e %d unidades ficam reservadas para sempre.", inv2.held());
        Checks.that(appResult.contains("aguardando pagamento"), "antes: o app engole a recusa e deixa o pedido aguardando");
        Checks.equal(2, inv2.held(), "antes: o app deixa 2 unidades reservadas");
    }

    static void scenario2_firstErrorOnly() {
        title("Cenário 2 — Antes: a validação para no primeiro erro");
        Inventory inv = Sample.inventory();
        CheckoutController site = new CheckoutController(new CheckoutService(inv, new CardGateway()));
        CheckoutRequest form = Sample.broken();
        say("o formulário chega com CEP \"0131-010\", número vazio e mouse com quantidade 0");
        int sends = 0;
        Response r;
        do {
            r = site.submit(form);
            sends++;
            say("envio %d → %s", sends, r);
            if (r.status() == 400) {
                firstErrorBodies.add(r.body());
                expectedExceptions += chain(site.lastError());
                // a cliente corrige só o que a mensagem disse
                if (r.body().startsWith("CEP")) form = form.withCep("01310-100");
                else if (r.body().startsWith("o número")) form = form.withNumber("1000");
                else form = Sample.cart(Sample.GOOD_CARD).withCep(form.cep()).withNumber(form.number());
            }
        } while (r.status() == 400);
        say("💥 %d envios para 3 erros que já estavam no primeiro formulário.", sends);
        Checks.equal(4, sends, "antes: 4 envios para 3 erros");
        Checks.equal(201, r.status(), "antes: o formulário corrigido é confirmado");

        section("Quanto custa usar exceção para o esperado");
        say("exceções criadas para erros esperados nos cenários 1 e 2: %d", expectedExceptions);
        Checks.equal(10, expectedExceptions, "antes: 10 exceções para erros esperados");
        say("  3 recusas × 2 (a do SDK e a RuntimeException que a embrulha) + 1 esgotado + 3 de validação");
        say("cada uma copia a pilha de chamadas: aqui, %d frames entre o throw do SDK e o controller;", frames);
        say("num app com framework web, filtros e proxies, a pilha é bem mais funda.");
        say("O custo de CPU é o menor problema: o pior é que a exceção esconde o erro do tipo, e quem pega decide às cegas.");
    }

    static void scenario3_after() {
        title("Cenário 3 — Depois: Result<T, E> clássico, erro de negócio como valor");
        Inventory inv = Sample.inventory();
        CardGateway gw = new CardGateway();
        CardPayments payments = new CardPayments(gw);
        var site = new principios.result.after.CheckoutController(
                new principios.result.after.CheckoutService(inv, payments));
        List<Response> panel = new ArrayList<>();

        section("A mesma cliente, o mesmo cartão sem saldo");
        Response first = site.submit(Sample.cart(Sample.POOR_CARD));
        panel.add(first);
        say("tentativa 1          → %s", first);
        Response second = site.submit(Sample.cart(Sample.GOOD_CARD));
        panel.add(second);
        say("troca para final 1111 → %s", second);
        say("gateway: %d cobranças, %d recusa, cartão %s; estoque: %d unidades presas.",
                gw.attempts(), gw.declines(Sample.POOR_CARD), gw.blocked(Sample.POOR_CARD) ? "bloqueado" : "livre", inv.held());
        Checks.equal(402, first.status(), "depois: cartão recusado vira 402, não 500");
        Checks.equal(201, second.status(), "depois: com outro cartão a compra é confirmada");
        Checks.equal(List.of(2, 1, false), List.of(gw.attempts(), gw.declines(Sample.POOR_CARD), gw.blocked(Sample.POOR_CARD)),
                "depois: 2 cobranças, 1 recusa e o cartão fica livre");
        Checks.equal(0, inv.held(), "depois: a recusa libera a reserva do estoque");

        section("Esgotado e estoque fora do ar");
        Response out = site.submit(Sample.monitor());
        panel.add(out);
        say("SKU-MON              → %s", out);
        inv.setDown(true);
        Response infra = site.submit(Sample.cart(Sample.GOOD_CARD));
        panel.add(infra);
        inv.setDown(false);
        say("estoque fora do ar   → %s", infra);
        long s5 = panel.stream().filter(Response::serverError).count();
        say("respostas 5xx: %d, a da falha real. 402 e 409 são respostas de negócio, com o que fazer.", s5);
        Checks.equal(List.of(409, 503), List.of(out.status(), infra.status()), "depois: esgotado é 409 e só a falha de infra é 5xx");
        Checks.equal(1L, s5, "depois: 1 resposta 5xx, a da falha real");

        section("O formulário com três problemas");
        Response f1 = site.submit(Sample.broken());
        say("envio 1 → %s", f1);
        Response f2 = site.submit(Sample.cart(Sample.GOOD_CARD));
        say("envio 2 → %s", f2);
        Checks.equal(422, f1.status(), "depois: o formulário quebrado volta 422");
        Checks.that(firstErrorBodies.size() == 3 && firstErrorBodies.stream().allMatch(f1.body()::contains),
                "depois: o 422 traz de uma vez os 3 erros que o antes mostrava um por envio");
        Checks.equal(201, f2.status(), "depois: o segundo envio é confirmado");
        Checks.equal(0, inv.held(), "depois: nenhuma unidade presa no fim");
        classicResponses.addAll(List.of(first, second, out, f1, infra));
        say("2 envios: a Validation acumula os problemas em vez de parar no primeiro.");
        Checks.equal(1, payments.converted(), "depois: só a exceção do SDK, convertida na borda");
        say("exceções para erros esperados: %d, a do SDK do cartão, convertida em Result na borda (CardPayments).", payments.converted());
        say("O switch do controller sobre CheckoutError.Kind ainda precisa de default: um Kind novo não é avisado pelo compilador.");
    }

    static void scenario4_modern() {
        title("Cenário 4 — Moderno: Result selado, erros selados e switch sem default");
        Inventory inv = Sample.inventory();
        CardGateway gw = new CardGateway();
        Checkout.Service service = new Checkout.Service(inv, gw);
        record Case(String label, CheckoutRequest req) { }
        List<Case> cases = List.of(
                new Case("cartão sem saldo   ", Sample.cart(Sample.POOR_CARD)),
                new Case("cartão final 1111  ", Sample.cart(Sample.GOOD_CARD)),
                new Case("monitor esgotado   ", Sample.monitor()),
                new Case("formulário quebrado", Sample.broken()));
        List<Response> modern = new ArrayList<>();
        for (Case c : cases) {
            Checkout.Result<Checkout.Order> result = service.checkout(c.req());
            Response http = Checkout.toHttp(result);
            modern.add(http);
            say("%s → %-36s → %s", c.label(), Checkout.caseOf(result), http);
        }
        inv.setDown(true);
        Response infra = Checkout.submit(service, Sample.cart(Sample.GOOD_CARD));
        modern.add(infra);
        say("%s → %-36s → %s", "estoque fora do ar ", "InfraException (não é Result)", infra);
        inv.setDown(false);
        say("estoque: %d unidades presas; exceções do SDK convertidas por Result.attempt: %d.", inv.held(), service.converted());
        Checks.equal(classicResponses, modern, "moderno = clássico nas 5 respostas HTTP");
        Checks.equal(List.of(0, 1), List.of(inv.held(), service.converted()), "moderno: nada preso no estoque e 1 exceção convertida");
        Checks.that(gw.attempts() == 2 && !gw.blocked(Sample.POOR_CARD), "moderno: 2 cobranças e o cartão fica livre");

        section("Um erro novo: CouponExpired, e o switch do controller ainda sem o caso");
        List<String> compile = CompileCheck.run();
        compile.forEach(l -> say("%s", l));
        Checks.that(compile.stream().anyMatch(l -> l.startsWith("(")) || compile.stream().anyMatch(l -> l.contains("does not cover all possible input values")),
                "moderno: sem o caso novo o switch não compila");
        say("O build quebra antes do deploy. No clássico, o mesmo erro novo cairia no default, em produção.");
        say("O caderno já usava Results sob outros nomes: Saved | Conflict (24), Committed | RolledBack (29),");
        say("o Outcome do Service Layer (30) e Quoted | Unavailable (37).");
    }
}
