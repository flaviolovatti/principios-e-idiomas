package principios.adt;

import static principios.common.Console.brl;
import static principios.common.Console.say;
import static principios.common.Console.section;
import static principios.common.Console.title;

import principios.common.Checks;
import principios.adt.after.PagamentoVisitor;
import principios.adt.before.Taxas;
import principios.adt.modern.Pagamentos;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Demo de tipos algébricos (sealed + records + switch) com taxas por meio de pagamento em 4 cenários.
 * Acompanhe a saída junto com docs/nivel-2/10-algebraic-data-types.html.
 */
public class AdtDemo {

    public static void main(String[] args) {
        Locale.setDefault(Locale.forLanguageTag("pt-BR"));
        scenario1_before();
        scenario2_visitor();
        scenario3_modern();
        scenario4_closedSet();
    }

    static void scenario1_before() {
        title("Cenário 1 — Antes: o meio novo cai no \"return 0\"");
        var pix = new Taxas.Pagamento("PIX", 10_000, 1);
        var cartao = new Taxas.Pagamento("CARTAO", 10_000, 3);
        var carteira = new Taxas.Pagamento("CARTEIRA", 10_000, 1);   // meio lançado semana passada
        say("Pix      R$ 100,00  taxa %s", brl(Taxas.taxa(pix)));
        say("Cartão 3x R$ 100,00 taxa %s", brl(Taxas.taxa(cartao)));
        say("Carteira R$ 100,00  taxa %s   ← deveria ser R$ 1,20", brl(Taxas.taxa(carteira)));
        Checks.equal(List.of(0L, 599L), List.of(Taxas.taxa(pix), Taxas.taxa(cartao)), "antes: Pix sem taxa e cartão 3x com R$ 5,99");
        Checks.equal(0L, Taxas.taxa(carteira), "antes: o meio novo cai no return 0 em silêncio");
        boolean quebrou = false;
        try {
            Taxas.descricao(carteira);
        } catch (IllegalStateException e) {
            quebrou = true;
            say("descricao(carteira) → %s (só em produção)", e.getMessage());
        }
        Checks.that(quebrou, "antes: a descrição do meio novo só quebra na execução");
        say("o compilador não avisa nada: a taxa errada é silenciosa e a descrição só quebra na execução.");
    }

    static void scenario2_visitor() {
        title("Cenário 2 — Depois: Visitor, o esquecimento vira erro de compilação");
        var p = new PagamentoVisitor.Cartao(10_000, 3);
        long taxa = p.aceitar(PagamentoVisitor.TAXA);
        say("taxa do cartão 3x: %s", brl(taxa));
        Checks.equal(List.of(Taxas.taxa(new Taxas.Pagamento("PIX", 10_000, 1)), Taxas.taxa(new Taxas.Pagamento("CARTAO", 10_000, 1)),
                        Taxas.taxa(new Taxas.Pagamento("CARTAO", 10_000, 3)), Taxas.taxa(new Taxas.Pagamento("BOLETO", 10_000, 1))),
                List.of(new PagamentoVisitor.Pix(10_000).aceitar(PagamentoVisitor.TAXA), new PagamentoVisitor.Cartao(10_000, 1).aceitar(PagamentoVisitor.TAXA),
                        taxa, new PagamentoVisitor.Boleto(10_000).aceitar(PagamentoVisitor.TAXA)),
                "Visitor = antes nas taxas de Pix, cartão 1x e 3x e boleto");
        say("para acrescentar a Carteira: uma classe, um método no Visitante e um em cada visitante existente.");
        say("custo: cada classe precisa de um aceitar() e cada operação nova vira um visitante inteiro.");
    }

    static void scenario3_modern() {
        title("Cenário 3 — Java moderno: sealed + records + switch exaustivo");
        Pagamentos.Pagamento[] lote = {
                new Pagamentos.Pix(10_000), new Pagamentos.Cartao(10_000, 1), new Pagamentos.Cartao(10_000, 3),
                new Pagamentos.Boleto(10_000), new Pagamentos.Carteira(10_000, "MeuPay")};
        List<Long> taxas = new java.util.ArrayList<>();
        for (var p : lote) {
            say("%-16s taxa %s", Pagamentos.descricao(p), brl(Pagamentos.taxa(p)));
            taxas.add(Pagamentos.taxa(p));
        }
        Checks.equal(List.of(Taxas.taxa(new Taxas.Pagamento("PIX", 10_000, 1)), Taxas.taxa(new Taxas.Pagamento("CARTAO", 10_000, 1)),
                        Taxas.taxa(new Taxas.Pagamento("CARTAO", 10_000, 3)), Taxas.taxa(new Taxas.Pagamento("BOLETO", 10_000, 1))),
                taxas.subList(0, 4), "moderno = antes nas taxas de Pix, cartão 1x e 3x e boleto");
        Checks.equal(120L, taxas.get(4), "moderno: a carteira cobra R$ 1,20, não cai em zero");
        Checks.equal(List.of("Cartão à vista", "Cartão em 3x", "Carteira MeuPay"),
                List.of(Pagamentos.descricao(lote[1]), Pagamentos.descricao(lote[2]), Pagamentos.descricao(lote[4])),
                "moderno: a guarda separa cartão à vista e a carteira tem descrição");
        section("Estado inválido não nasce");
        boolean recusado = false;
        try {
            new Pagamentos.Cartao(10_000, 0);
        } catch (IllegalArgumentException e) {
            recusado = true;
            say("new Cartao(10000, 0) → %s", e.getMessage());
        }
        Checks.that(recusado, "moderno: cartão com 0 parcelas não pode ser criado");
    }

    static void scenario4_closedSet() {
        title("Cenário 4 — O conjunto fechado é visível em tempo de execução");
        var variantes = Arrays.stream(Pagamentos.Pagamento.class.getPermittedSubclasses()).map(Class::getSimpleName).toList();
        say("variantes permitidas: %s", variantes);
        Checks.equal(List.of("Pix", "Cartao", "Boleto", "Carteira"), variantes, "o conjunto selado tem exatamente as 4 variantes");
        say("o switch de taxa() e o de descricao() cobrem as %d. Uma quinta em \"permits\" faz os dois deixarem de compilar.", variantes.size());
    }
}
