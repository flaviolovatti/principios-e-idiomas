package principios.isp.after;

/** Papel: extrato de repasse por API. */
public interface PayoutSource {

    long payoutCents(String month);
}
