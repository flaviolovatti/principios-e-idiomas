package principios.dip.after;

import principios.dip.Config;
import principios.dip.CorreiosHttpClient;
import principios.dip.JadlogApi;
import principios.dip.ServerClock;
import principios.dip.after.domain.ShippingPolicy;
import principios.dip.after.domain.ShippingQuotes;
import principios.dip.after.infra.CorreiosQuotes;
import principios.dip.after.infra.JadlogQuotes;

/**
 * O único lugar que conhece as peças concretas e as monta. Trocar de transportadora é mudar uma linha aqui;
 * a regra não é editada nem recompilada.
 */
public final class CompositionRoot {

    private CompositionRoot() {
    }

    public static ShippingPolicy build(String carrier) {
        ShippingQuotes quotes = switch (carrier) {
            case "correios" -> new CorreiosQuotes(new CorreiosHttpClient(Config.CORREIOS_URL, Config.CORREIOS_TOKEN));
            case "jadlog" -> new JadlogQuotes(new JadlogApi(Config.JADLOG_KEY));
            default -> throw new IllegalArgumentException("transportadora desconhecida: " + carrier);
        };
        return new ShippingPolicy(ServerClock.clock(), quotes);   // em produção: Clock.system(ZONE)
    }
}
