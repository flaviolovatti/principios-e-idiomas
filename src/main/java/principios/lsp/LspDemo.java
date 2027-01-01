package principios.lsp;

import static principios.common.Console.brl;
import static principios.common.Console.say;
import static principios.common.Console.section;
import static principios.common.Console.title;
import static principios.lsp.Sample.*;

import principios.lsp.after.CapabilityContract;
import principios.lsp.after.ExtendedWarranty;
import principios.lsp.after.Sellable;
import principios.lsp.before.Cart;
import principios.lsp.before.DigitalProduct;
import principios.lsp.before.GiftCard;
import principios.lsp.before.PatchedCart;
import principios.lsp.before.PreorderProduct;
import principios.lsp.before.Product;
import principios.lsp.before.ProductContract;
import principios.lsp.before.ShippingLabels;
import principios.lsp.modern.Items;
import principios.lsp.modern.Items.Inventory;
import principios.lsp.modern.Items.Line;
import principios.lsp.modern.Items.Outcome;
import principios.common.Checks;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Demo do LSP (Liskov Substitution) no carrinho da loja em 4 cenários.
 * Acompanhe a saída junto com docs/nivel-1/03-lsp.html.
 */
public class LspDemo {

    public static void main(String[] args) {
        Locale.setDefault(Locale.forLanguageTag("pt-BR"));
        scenario1_before();
        scenario2_contract();
        scenario3_after();
        scenario4_modern();
    }

    // ---------- before ----------
    static Product fone() { return new Product(FONE_SKU, FONE, FONE_PRICE, FONE_GRAMS, FONE_STOCK); }
    static Product ebook() { return new DigitalProduct(EBOOK_SKU, EBOOK, EBOOK_PRICE); }
    static Product vale() { return new GiftCard(VALE_SKU, VALE, VALE_PRICE, VALE_GRAMS, VALE_STOCK); }
    static Product console() { return new PreorderProduct(CONSOLE_SKU, CONSOLE, CONSOLE_PRICE, CONSOLE_GRAMS, CONSOLE_BATCH); }

    static void scenario1_before() {
        title("Cenário 1 — Antes: subtipos que o carrinho não aguenta");
        section("Carrinho só com o fone");
        Receipt foneOnly = new Cart().add(fone(), 1).checkout(COUPON);
        print(foneOnly);
        Checks.equal(new Receipt(34_990, 3_499, 2_300, 33_791), foneOnly, "antes: o carrinho só com o fone");

        section("Entra o e-book");
        RuntimeException e1 = attempt(() -> new Cart().add(fone(), 1).add(ebook(), 1).checkout(0));
        Checks.that(e1 instanceof UnsupportedOperationException, "antes: o e-book derruba o frete com exceção nova");
        say("O frete chama weightGrams() em todo Product, e o DigitalProduct respondeu com uma exceção que a base não prevê.");

        section("Vale-presente com o cupom de 10%");
        RuntimeException e2 = attempt(() -> new Cart().add(fone(), 1).add(vale(), 1).checkout(COUPON));
        Checks.that(e2 instanceof UnsupportedOperationException, "antes: o vale com cupom derruba o checkout");
        say("Sem cupom passa; com cupom, o checkout inteiro cai por causa de um item.");

        section("Dois consoles na pré-venda");
        RuntimeException e3 = attempt(() -> new Cart().add(console(), 2).checkout(0));
        Checks.that(e3 instanceof IllegalArgumentException, "antes: a pré-venda recusa qty 2, pré-condição mais forte");
        say("A base aceita qualquer qty ≥ 1; a pré-venda só aceita 1. Pré-condição mais forte no subtipo.");

        section("O conserto de sempre: instanceof");
        PatchedCart cart = new PatchedCart().add(fone(), 1).add(ebook(), 1).add(vale(), 1).add(console(), 2);
        Receipt patched = cart.checkout(COUPON);
        print(patched);
        Checks.equal(new Receipt(850_780, 84_078, 8_700, 775_402), patched, "antes remendado: o carrinho dos 4 itens");
        List<String> labels = ShippingLabels.labels(cart.lines());
        labels.forEach(l -> say("  etiqueta: %s", l));
        say("💥 4 instanceof de classe concreta: 3 no PatchedCart e 1 no ShippingLabels. Cada subtipo novo pede mais.");

        section("Pré-venda: " + PREORDER_CUSTOMERS + " clientes, lote de " + CONSOLE_BATCH);
        Product xr = console();
        int sold = 0;
        for (int i = 0; i < PREORDER_CUSTOMERS; i++) {
            new PatchedCart().add(xr, 1).checkout(0);
            sold++;
        }
        say("pedidos pagos: %d · lote do fornecedor: %d · estoque no sistema: %d", sold, CONSOLE_BATCH, xr.stock());
        Checks.equal(PREORDER_CUSTOMERS, sold, "antes: a pré-venda vende para todos os clientes");
        Checks.equal(CONSOLE_BATCH, xr.stock(), "antes: reserveStock devolve true e o estoque não baixa");
        say("💥 %d clientes pagaram %s por um console que não existe.", sold - CONSOLE_BATCH, brl(CONSOLE_PRICE));
        say("reserveStock devolveu true %d vezes sem reservar nada: pós-condição mais fraca, e nenhum instanceof pega isso.", sold);
    }

    static void scenario2_contract() {
        title("Cenário 2 — O contrato de Product contra cada subtipo");
        List<String> types = List.of("Product", "DigitalProduct", "GiftCard", "PreorderProduct");
        List<Supplier<Product>> fresh = List.of(LspDemo::fone, LspDemo::ebook, LspDemo::vale, LspDemo::console);
        List<List<ProductContract.Check>> results = new ArrayList<>();
        fresh.forEach(f -> results.add(ProductContract.run(f)));
        say("%-40s %-8s %-8s %-8s %s", "verificação", "Product", "Digital", "GiftCard", "Preorder");
        for (int i = 0; i < ProductContract.NAMES.size(); i++) {
            List<String> marks = new ArrayList<>();
            for (List<ProductContract.Check> r : results) {
                marks.add(r.get(i).ok() ? "✓" : "✗");
            }
            say("%-40s %-8s %-8s %-8s %s", ProductContract.NAMES.get(i), marks.get(0), marks.get(1), marks.get(2), marks.get(3));
        }
        for (int i = 0; i < ProductContract.NAMES.size(); i++) {
            Checks.that(results.get(0).get(i).ok(), "contrato: Product cumpre " + ProductContract.NAMES.get(i));
        }
        Checks.equal(List.of(1L, 1L, 4L), results.subList(1, 4).stream().map(r -> r.stream().filter(c -> !c.ok()).count()).toList(),
                "contrato: Digital quebra 1, GiftCard 1, Preorder 4 verificações");
        section("Por que falharam");
        for (int t = 1; t < types.size(); t++) {
            for (ProductContract.Check c : results.get(t)) {
                if (!c.ok()) {
                    say("%-16s %-40s %s", types.get(t), c.name(), c.note());
                }
            }
        }
        say("Product passa em tudo. Cada subtipo quebra uma promessa da base:");
        say("  exceção nova (DigitalProduct, GiftCard), pré-condição mais forte (reserveStock(2)) e pós-condição mais fraca");
        say("  (reserveStock(1) devolve true sem baixar nada) no PreorderProduct.");
        say("\"É um produto\" é verdade no mundo; no código, \"é um\" quer dizer \"cumpre o contrato de\".");
    }

    // ---------- after ----------
    static principios.lsp.after.PhysicalProduct fone2() {
        return new principios.lsp.after.PhysicalProduct(FONE_SKU, FONE, FONE_PRICE, FONE_GRAMS, FONE_STOCK);
    }
    static principios.lsp.after.DigitalProduct ebook2() {
        return new principios.lsp.after.DigitalProduct(EBOOK_SKU, EBOOK, EBOOK_PRICE);
    }
    static principios.lsp.after.GiftCard vale2() {
        return new principios.lsp.after.GiftCard(VALE_SKU, VALE, VALE_PRICE, VALE_GRAMS, VALE_STOCK);
    }
    static principios.lsp.after.PreorderProduct console2() {
        return new principios.lsp.after.PreorderProduct(CONSOLE_SKU, CONSOLE, CONSOLE_PRICE, CONSOLE_GRAMS, CONSOLE_BATCH);
    }

    static void scenario3_after() {
        title("Cenário 3 — Depois: capacidades em vez de \"é um\"");
        section("O mesmo carrinho");
        var cart = new principios.lsp.after.Cart()
                .add(fone2(), 1).add(ebook2(), 1).add(vale2(), 1).add(console2(), 2);
        Receipt after = cart.checkout(COUPON);
        print(after);
        Checks.equal(new PatchedCart().add(fone(), 1).add(ebook(), 1).add(vale(), 1).add(console(), 2).checkout(COUPON), after,
                "depois = antes remendado no carrinho dos 4 itens");
        Checks.equal(new Cart().add(fone(), 1).checkout(COUPON), new principios.lsp.after.Cart().add(fone2(), 1).checkout(COUPON),
                "depois = antes no carrinho só com o fone");
        Checks.equal(new Cart().add(fone(), 1).add(vale(), 1).checkout(0),
                new principios.lsp.after.Cart().add(fone2(), 1).add(vale2(), 1).checkout(0),
                "depois = antes em fone + vale sem cupom, onde o antes funcionava");
        say("Mesmo total do PatchedCart, com 0 instanceof de classe concreta: o carrinho pergunta Shippable, Discountable, Reservable.");

        section("Um contrato por capacidade, contra quem a declara");
        List<Supplier<? extends Sellable>> types = List.of(LspDemo::fone2, LspDemo::ebook2, LspDemo::vale2, LspDemo::console2,
                () -> new ExtendedWarranty(GARANTIA_SKU, GARANTIA, GARANTIA_PRICE));
        say("%-18s %-10s %-13s %s", "tipo", "Shippable", "Discountable", "Reservable");
        List<CapabilityContract.Row> rows = CapabilityContract.runAll(types);
        for (CapabilityContract.Row r : rows) {
            say("%-18s %-10s %-13s %s", r.type(), r.shippable(), r.discountable(), r.reservable());
        }
        Checks.that(rows.stream().flatMap(r -> java.util.stream.Stream.of(r.shippable(), r.discountable(), r.reservable()))
                .allMatch(m -> m.equals("✓") || m.equals("—")), "depois: todo tipo cumpre cada capacidade que declara");
        Checks.equal(List.of("—", "✓", "—"), List.of(rows.get(1).shippable(), rows.get(1).discountable(), rows.get(1).reservable()),
                "depois: o e-book não promete frete nem estoque");
        say("\"—\" não é falha: o tipo não promete aquilo. Ninguém promete o que não cumpre.");

        section("Pré-venda: " + PREORDER_CUSTOMERS + " clientes, lote de " + CONSOLE_BATCH);
        var xr = console2();
        int paid = 0;
        int refused = 0;
        for (int i = 0; i < PREORDER_CUSTOMERS; i++) {
            try {
                new principios.lsp.after.Cart().add(xr, 1).checkout(0);
                paid++;
            } catch (principios.lsp.after.Cart.SoldOutException e) {
                refused++;
            }
        }
        say("pedidos pagos: %d · recusados com \"esgotado\": %d · lote restante: %d", paid, refused, xr.available());
        Checks.equal(CONSOLE_BATCH, paid, "depois: vende exatamente o lote");
        Checks.equal(0, xr.available(), "depois: a reserva baixa o lote até zero");

        section("Tipo novo: garantia estendida");
        var cart2 = new principios.lsp.after.Cart()
                .add(fone2(), 1).add(new ExtendedWarranty(GARANTIA_SKU, GARANTIA, GARANTIA_PRICE), 1);
        Receipt withWarranty = cart2.checkout(COUPON);
        print(withWarranty);
        Receipt foneAfter = new principios.lsp.after.Cart().add(fone2(), 1).checkout(COUPON);
        Checks.equal(foneAfter.subtotalCents() + GARANTIA_PRICE, withWarranty.subtotalCents(), "garantia: entra no subtotal");
        Checks.equal(foneAfter.discountCents(), withWarranty.discountCents(), "garantia: sem cupom sobre ela");
        say("ExtendedWarranty é só Sellable: sem frete, sem cupom, sem estoque. O Cart não mudou uma linha.");
    }

    // ---------- modern ----------
    static void scenario4_modern() {
        title("Cenário 4 — Moderno: sealed + records, a variação como dado");
        Items.Item fone = new Items.Physical(FONE_SKU, FONE, FONE_PRICE, FONE_GRAMS);
        Items.Item ebook = new Items.Digital(EBOOK_SKU, EBOOK, EBOOK_PRICE);
        Items.Item vale = new Items.GiftCard(VALE_SKU, VALE, VALE_PRICE, VALE_GRAMS);
        Items.Item xr = new Items.Preorder(CONSOLE_SKU, CONSOLE, CONSOLE_PRICE, CONSOLE_GRAMS);
        Inventory stock = new Inventory().put(FONE_SKU, FONE_STOCK).put(VALE_SKU, VALE_STOCK).put(CONSOLE_SKU, CONSOLE_BATCH);

        section("O mesmo carrinho");
        Outcome o = Items.checkout(List.of(new Line(fone, 1), new Line(ebook, 1), new Line(vale, 1), new Line(xr, 2)), COUPON, stock);
        Receipt modernReceipt = null;
        if (o instanceof Outcome.Paid(var r)) {
            print(r);
            modernReceipt = r;
        }
        Checks.equal(new PatchedCart().add(fone(), 1).add(ebook(), 1).add(vale(), 1).add(console(), 2).checkout(COUPON), modernReceipt,
                "moderno = antes remendado no carrinho dos 4 itens");
        Checks.equal(0, Items.grams(ebook), "moderno: e-book pesa 0, sem exceção");
        Checks.equal(VALE_PRICE, Items.unitPrice(vale, COUPON), "moderno: o vale ignora o cupom, sem exceção");
        say("grams(ebook) = %d · unitPrice(vale, 10) = %s · counted(ebook) = %s",
                Items.grams(ebook), brl(Items.unitPrice(vale, COUPON)), Items.counted(ebook));

        section("Pré-venda: " + PREORDER_CUSTOMERS + " clientes, lote de " + CONSOLE_BATCH);
        Inventory batch = new Inventory().put(CONSOLE_SKU, CONSOLE_BATCH);
        int paid = 0;
        int refused = 0;
        String last = "";
        for (int i = 0; i < PREORDER_CUSTOMERS; i++) {
            switch (Items.checkout(List.of(new Line(xr, 1)), 0, batch)) {
                case Outcome.Paid p -> paid++;
                case Outcome.SoldOut(var name, var wanted, var left) -> {
                    refused++;
                    last = "SoldOut(" + name + ", queria " + wanted + ", restam " + left + ")";
                }
            }
        }
        say("Paid: %d · SoldOut: %d · último: %s", paid, refused, last);
        Checks.equal(CONSOLE_BATCH, paid, "moderno: vende exatamente o lote");
        say("O resultado selado obriga quem chama a tratar o esgotado; não há reserva que \"sempre dá certo\".");

        section("O que o compilador cobra");
        say("Acrescentar Subscription ao permits faz grams, unitPrice e counted pararem de compilar:");
        say("\"the switch expression does not cover all possible input values\". Alguém precisa decidir o frete e o cupom");
        say("da assinatura antes de ela chegar ao carrinho, em vez de descobrir em produção.");

        section("O JDK também negocia o contrato");
        List<Integer> fixed = List.of(1, 2);
        try {
            fixed.add(3);
        } catch (UnsupportedOperationException e) {
            say("List.of(1, 2).add(3) → %s", e.getClass().getSimpleName());
        }
        say("List documenta add como \"optional operation\": a exceção está no contrato, então não é violação do LSP.");
        say("Mas o tipo não diz se o add funciona: quem recebe uma List só descobre rodando. Foi a troca do JDK para não ter");
        say("uma interface por capacidade (lista só de leitura × lista mutável), que é o desenho do after.");
    }

    // ---------- helpers ----------
    private static void print(Receipt r) {
        say("subtotal %s · desconto −%s · frete %s · total %s",
                brl(r.subtotalCents()), brl(r.discountCents()), brl(r.freightCents()), brl(r.totalCents()));
    }

    /** Devolve a exceção que derrubou o checkout, ou null se ele passou. */
    private static RuntimeException attempt(Supplier<Receipt> s) {
        try {
            print(s.get());
            return null;
        } catch (RuntimeException e) {
            say("💥 %s: %s", e.getClass().getSimpleName(), e.getMessage());
            return e;
        }
    }
}
