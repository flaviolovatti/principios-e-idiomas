package principios.isp;

import static principios.common.Console.brl;
import static principios.common.Console.say;
import static principios.common.Console.section;
import static principios.common.Console.title;

import principios.common.Checks;
import principios.isp.Probe.Kind;
import principios.isp.after.AdsManager;
import principios.isp.after.CatalogPublisher;
import principios.isp.after.FakeOrderSource;
import principios.isp.after.OrderSource;
import principios.isp.after.PayoutSource;
import principios.isp.after.QuestionInbox;
import principios.isp.after.ReturnsHandler;
import principios.isp.after.StockSync;
import principios.isp.after.Wiring;
import principios.isp.before.FakeMarketplace;
import principios.isp.before.FeiraLocalIntegration;
import principios.isp.before.MarketplaceIntegration;
import principios.isp.before.MegaMarketIntegration;
import principios.isp.before.OrderImportJob;
import principios.isp.before.ReturnsJob;
import principios.isp.before.VitrineIntegration;
import principios.isp.modern.Channels;
import principios.isp.modern.Channels.Channel;
import principios.isp.modern.Channels.Orders;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Demo do ISP com as integrações de marketplace em 4 cenários.
 * Acompanhe a saída junto com docs/nivel-1/04-isp.html.
 */
public class IspDemo {

    public static void main(String[] args) {
        Locale.setDefault(Locale.forLanguageTag("pt-BR"));
        scenario1_fatInterface();
        scenario2_costOfChange();
        scenario3_roles();
        scenario4_modern();
    }

    static void scenario1_fatInterface() {
        title("Cenário 1 — Antes: uma interface de 13 métodos para três canais");
        section("A sonda chama os 13 métodos em cada canal");
        say("%-24s %5s %11s %6s", "canal", "real", "silencioso", "lança");
        List<Probe.Result> megaProbe = probeRow("MegaMarketIntegration", MegaMarketIntegration::new);
        List<Probe.Result> feiraProbe = probeRow("FeiraLocalIntegration", FeiraLocalIntegration::new);
        List<Probe.Result> vitrineProbe = probeRow("VitrineIntegration", VitrineIntegration::new);
        Checks.equal(13L, Probe.count(megaProbe, Kind.REAL), "antes: a MegaMarket implementa os 13 métodos de verdade");
        Checks.equal(List.of(7L, 5L, 1L), List.of(Probe.count(feiraProbe, Kind.REAL), Probe.count(feiraProbe, Kind.SILENT),
                Probe.count(feiraProbe, Kind.THROWS)), "antes: FeiraLocal com 7 reais, 5 silenciosos e 1 que lança");
        Checks.equal(List.of(2L, 2L, 9L), List.of(Probe.count(vitrineProbe, Kind.REAL), Probe.count(vitrineProbe, Kind.SILENT),
                Probe.count(vitrineProbe, Kind.THROWS)), "antes: Vitrine com 2 reais, 2 silenciosos e 9 que lançam");
        Checks.that(feiraProbe.contains(new Probe.Result("processReturn", Kind.SILENT)), "antes: processReturn da FeiraLocal é silencioso");
        say("Silencioso = voltou sem falar com o marketplace. A FeiraLocal tem 5 métodos assim, entre eles");
        say("processReturn (vazio) e payoutCents (devolve 0: o financeiro vê R$ 0,00 de repasse).");

        section("O job noturno de devoluções, nos canais na ordem em que foram integrados");
        MarketplaceApi feiraApi = Sample.feira(), vitrineApi = Sample.vitrine(), megaApi = Sample.mega();
        Backoffice bo = new Backoffice();
        List<MarketplaceIntegration> channels = List.of(new FeiraLocalIntegration(feiraApi),
                new VitrineIntegration(vitrineApi), new MegaMarketIntegration(megaApi));
        boolean stopped = false;
        try {
            new ReturnsJob(bo).run(channels);
            say("job terminou");
        } catch (UnsupportedOperationException e) {
            stopped = true;
            say("💥 Vitrine.pendingReturns() → UnsupportedOperationException: %s. O job parou.", e.getMessage());
        }
        long feiraCents = sum(feiraApi.openClaims());
        Checks.that(stopped, "antes: o job de devoluções para na Vitrine");
        Checks.equal(feiraApi.openClaims(), bo.markedRefunded(), "antes: o backoffice marca como estornadas as reclamações que seguem abertas na FeiraLocal");
        Checks.equal(38_700L, bo.markedCents(), "antes: R$ 387,00 marcados como estornados");
        Checks.that(feiraApi.refunded().isEmpty(), "antes: nenhum estorno de verdade na FeiraLocal");
        Checks.equal(Sample.mega().openClaims(), megaApi.openClaims(), "antes: as devoluções da MegaMarket nem são lidas");
        Checks.that(megaApi.refunded().isEmpty(), "antes: nada estornado na MegaMarket");
        say("FeiraLocal: %d devoluções marcadas como estornadas no backoffice (%s)", bo.markedRefunded().size(), brl(bo.markedCents()));
        say("💥 estornos de verdade na FeiraLocal: %d; as %d reclamações continuam abertas lá (%s)",
                feiraApi.refunded().size(), feiraApi.openClaims().size(), brl(feiraCents));
        say("💥 MegaMarket: %d devoluções (%s) nem foram lidas; ficam para a noite seguinte, que vai parar no mesmo lugar",
                megaApi.openClaims().size(), brl(sum(megaApi.openClaims())));
        say("O processReturn vazio da FeiraLocal compila, passa e mente: o backoffice diz que estornou.");
    }

    static void scenario2_costOfChange() {
        title("Cenário 2 — Antes: o fake de 13 métodos e o syncAds que muda quatro classes");
        section("Teste do OrderImportJob com o FakeMarketplace");
        FakeMarketplace fake = new FakeMarketplace(List.of(new MarketOrder("T-1", "teste", 1_000), new MarketOrder("T-2", "teste", 2_000)));
        int n = new OrderImportJob().run(fake);
        int total = MarketplaceIntegration.class.getMethods().length;
        say("o job importou %d pedidos e usou %d métodos: %s", n, fake.used().size(), String.join(", ", fake.used()));
        Checks.equal(2, n, "antes: o job importa os 2 pedidos do fake");
        Checks.equal(List.of("pullOrders", "confirmShipment"), List.copyOf(fake.used()), "antes: o job usa só pullOrders e confirmShipment");
        Checks.equal(13, total, "antes: a interface gorda tem 13 métodos");
        say("💥 o fake implementa %d: %d deles lançam \"o teste não usa\" e só existem para compilar", total, total - fake.used().size());

        section("O marketing pede syncAds(...) para sincronizar os anúncios da MegaMarket");
        record Impl(String name, Function<MarketplaceApi, ?> factory) { }
        List<Impl> impls = List.of(new Impl("MegaMarketIntegration", MegaMarketIntegration::new),
                new Impl("FeiraLocalIntegration", FeiraLocalIntegration::new),
                new Impl("VitrineIntegration", VitrineIntegration::new),
                new Impl("FakeMarketplace", api -> new FakeMarketplace(List.of())));
        long stubs = 0;
        for (Impl i : impls) {
            List<Probe.Result> r = Probe.run(MarketplaceIntegration.class, i.factory());
            long s = r.size() - Probe.count(r, Kind.REAL);
            if (i.name().equals("FakeMarketplace")) {
                s = Probe.count(r, Kind.THROWS);
            }
            stubs += s;
            say("  %-22s precisa ganhar syncAds (hoje com %2d métodos que não fazem nada de útil)", i.name(), s);
        }
        say("quem usa syncAds: 1 classe (o painel de anúncios). Quem muda: %d classes.", impls.size());
        Checks.equal(28L, stubs, "antes: 28 stubs entre os três canais e o fake");
        say("💥 stubs no código: %d hoje, %d depois do syncAds (+3: FeiraLocal, Vitrine e o fake)", stubs, stubs + 3);
        say("E o job de estoque, que só chama syncStock, é recompilado e reimplantado junto.");
    }

    static void scenario3_roles() {
        title("Cenário 3 — Depois: uma interface por papel");
        section("Quem implementa o quê");
        List<Class<?>> roles = List.of(CatalogPublisher.class, StockSync.class, OrderSource.class, ReturnsHandler.class,
                QuestionInbox.class, AdsManager.class, PayoutSource.class);
        MarketplaceApi feiraApi = Sample.feira(), vitrineApi = Sample.vitrine(), megaApi = Sample.mega();
        Wiring w = new Wiring(megaApi, feiraApi, vitrineApi);
        say("%-12s %s", "", roles.stream().map(r -> String.format("%-10s", shortName(r))).collect(Collectors.joining()));
        for (Object c : w.all()) {
            StringBuilder sb = new StringBuilder();
            int methods = 0;
            for (Class<?> r : roles) {
                boolean has = r.isInstance(c);
                if (has) methods += r.getMethods().length;
                sb.append(String.format("%-10s", has ? "✓" : "·"));
            }
            say("%-12s %s%2d métodos", c.getClass().getSimpleName(), sb, methods);
        }
        long stubs = 0;
        for (Object c : w.all()) {
            for (Class<?> r : roles) {
                if (r.isInstance(c)) {
                    stubs += countNotReal(r, c);
                }
            }
        }
        say("stubs: %d. Cada canal implementa só o que o marketplace faz.", stubs);
        Checks.equal(0L, stubs, "depois: nenhum stub, cada canal implementa só os papéis que tem");

        section("O mesmo job de devoluções, montado pelo Wiring");
        w.returnsJob().run(w.returnsHandlers());
        say("MegaMarket: %d estornadas pela API (%s); o backoffice marcou %d (%s)",
                megaApi.refunded().size(), brl(sum(megaApi.refunded())), w.backoffice.markedRefunded().size(), brl(w.backoffice.markedCents()));
        say("canais fora do job: %s", String.join(", ", w.withoutReturns()));
        List<ReturnRequest> megaClaims = Sample.mega().openClaims();
        Checks.equal(megaClaims, megaApi.refunded(), "depois: as 9 devoluções da MegaMarket são estornadas pela API");
        Checks.equal(megaApi.refunded(), w.backoffice.markedRefunded(), "depois: o backoffice marca exatamente o que a API estornou");
        Checks.equal(107_805L, w.backoffice.markedCents(), "depois: R$ 1.078,05 marcados");
        Checks.that(megaApi.openClaims().isEmpty(), "depois: nenhuma devolução da MegaMarket fica aberta");
        Checks.equal(List.of("FeiraLocal", "Vitrine"), w.withoutReturns(), "depois: FeiraLocal e Vitrine ficam fora do job");
        Checks.equal(Sample.feira().openClaims(), feiraApi.openClaims(), "depois: as reclamações da FeiraLocal seguem abertas e não são marcadas");
        say("FeiraLocal: %d reclamações abertas (%s), e o backoffice não diz que estornou: o atendimento sabe que é no painel",
                feiraApi.openClaims().size(), brl(sum(feiraApi.openClaims())));
        say("List.of(feira, mega) como List<ReturnsHandler> não compila: o erro aparece na montagem, não às 3 da manhã.");

        section("Testes e mudanças");
        FakeOrderSource fake = new FakeOrderSource(List.of(new MarketOrder("T-1", "teste", 1_000), new MarketOrder("T-2", "teste", 2_000)));
        int n = new principios.isp.after.OrderImportJob().run(fake);
        say("fake do OrderImportJob: %d métodos (OrderSource), importou %d pedidos", OrderSource.class.getMethods().length, n);
        int nBefore = new OrderImportJob().run(new FakeMarketplace(List.of(new MarketOrder("T-1", "teste", 1_000), new MarketOrder("T-2", "teste", 2_000))));
        Checks.equal(nBefore, n, "depois = antes nos pedidos importados do fake");
        Checks.equal(3, OrderSource.class.getMethods().length, "depois: o fake do job de pedidos implementa 3 métodos");
        say("syncAds entra em AdsManager: mudam 2 classes (MegaMarket e FakeAdsManager), 0 stubs novos");
        int calls = new principios.isp.after.StockJob().run(w.stockSyncs(), java.util.Map.of("SKU-1", 4, "SKU-2", 0));
        Checks.equal(4, calls, "depois: o job de estoque faz 4 chamadas nos canais com StockSync");
        Checks.equal(1, StockSync.class.getMethods().length, "depois: StockSync tem 1 método");
        say("job de estoque: %d chamadas em FeiraLocal e MegaMarket; depende de StockSync (1 método) e nem é recompilado", calls);
    }

    static void scenario4_modern() {
        title("Cenário 4 — Moderno: capacidades seladas, records de funções e fakes de uma linha");
        MarketplaceApi feiraApi = Sample.feira(), vitrineApi = Sample.vitrine(), megaApi = Sample.mega();
        List<Channel> channels = List.of(Channels.feiraLocal(feiraApi), Channels.vitrine(vitrineApi), Channels.megaMarket(megaApi));

        section("Cada canal é a lista do que ele faz");
        for (Channel c : channels) {
            say("%-11s %s", c.name(), c.capabilities().stream().map(Channels::describe).collect(Collectors.joining(" · ")));
        }

        section("Job de devoluções com pattern matching em Returns(pending, refund)");
        Backoffice bo = new Backoffice();
        int refunded = Channels.runReturns(channels, bo);
        Checks.equal(Sample.mega().openClaims(), megaApi.refunded(), "moderno = depois: as mesmas 9 devoluções estornadas na MegaMarket");
        Checks.equal(megaApi.refunded(), bo.markedRefunded(), "moderno: o backoffice marca exatamente o que a API estornou");
        Checks.equal(9, refunded, "moderno: 9 marcadas");
        Checks.equal(Sample.feira().openClaims(), feiraApi.openClaims(), "moderno: a FeiraLocal não entra no job");
        say("%d estornadas na MegaMarket (%s), %d marcadas; FeiraLocal e Vitrine não têm Returns e não entram",
                megaApi.refunded().size(), brl(sum(megaApi.refunded())), refunded);

        section("Fake de pedidos com lambdas, sem classe");
        List<String> confirmed = new ArrayList<>();
        Orders fake = new Orders(() -> List.of(new MarketOrder("T-1", "teste", 1_000), new MarketOrder("T-2", "teste", 2_000)),
                (id, tracking) -> confirmed.add(id), id -> { });
        int imported = Channels.importOrders(fake);
        say("Channels.importOrders(fake) → %d pedidos, confirmados %s", imported, confirmed);
        Checks.equal(2, imported, "moderno = depois: 2 pedidos importados do fake");
        Checks.equal(List.of("T-1", "T-2"), confirmed, "moderno: os 2 pedidos são confirmados");

        section("Quantas funções cada cliente enxerga");
        say("job de devoluções → Returns: %d · job de estoque → Stock: %d · importação → Orders: %d · painel → Ads: %d",
                Channels.functionsOf(Channels.Returns.class), Channels.functionsOf(Channels.Stock.class),
                Channels.functionsOf(Channels.Orders.class), Channels.functionsOf(Channels.Ads.class));
        Checks.equal(List.of(2, 1, 3, 2), List.of(Channels.functionsOf(Channels.Returns.class), Channels.functionsOf(Channels.Stock.class),
                Channels.functionsOf(Channels.Orders.class), Channels.functionsOf(Channels.Ads.class)), "moderno: cada cliente enxerga só as funções do seu papel");
        say("Antes, cada um deles enxergava 13. Seis papéis e 11 funções na MegaMarket: agrupar por papel, não um record por função.");
        say("O switch de describe é exaustivo: um papel novo (perguntas, por exemplo) não compila até ser tratado.");
    }

    private static List<Probe.Result> probeRow(String name, Function<MarketplaceApi, MarketplaceIntegration> factory) {
        List<Probe.Result> r = Probe.run(MarketplaceIntegration.class, factory);
        say("%-24s %5d %11d %6d", name, Probe.count(r, Kind.REAL), Probe.count(r, Kind.SILENT), Probe.count(r, Kind.THROWS));
        return r;
    }

    private static long countNotReal(Class<?> role, Object channel) {
        Function<MarketplaceApi, ?> factory = api -> switch (channel.getClass().getSimpleName()) {
            case "MegaMarket" -> new principios.isp.after.MegaMarket(api);
            case "FeiraLocal" -> new principios.isp.after.FeiraLocal(api);
            default -> new principios.isp.after.Vitrine(api);
        };
        List<Probe.Result> r = Probe.run(role, factory);
        return r.size() - Probe.count(r, Kind.REAL);
    }

    private static String shortName(Class<?> role) {
        return role.getSimpleName().replaceAll("(Publisher|Sync|Source|Handler|Inbox|Manager)$", "");
    }

    private static long sum(List<ReturnRequest> rs) {
        return rs.stream().mapToLong(ReturnRequest::amountCents).sum();
    }
}
