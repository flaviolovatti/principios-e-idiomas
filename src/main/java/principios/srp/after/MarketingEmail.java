package principios.srp.after;

import static principios.common.Console.brl;

/** Do marketing: o texto do e-mail. Usa os fatos do pedido, não a base fiscal. */
public final class MarketingEmail {

    public String subject(Order o) {
        return "Seu pedido " + o.id();
    }

    public String body(Order o) {
        return "Você pagou " + brl(o.chargedCents()) + " e economizou " + brl(o.couponCents()) + " com o cupom.";
    }
}
