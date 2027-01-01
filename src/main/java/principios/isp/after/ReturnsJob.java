package principios.isp.after;

import principios.isp.Backoffice;
import principios.isp.ReturnRequest;

import java.util.List;

/** O mesmo laço de antes, mas recebe só quem é ReturnsHandler: não tem como receber a Vitrine. */
public final class ReturnsJob {

    private final Backoffice backoffice;

    public ReturnsJob(Backoffice backoffice) {
        this.backoffice = backoffice;
    }

    public void run(List<? extends ReturnsHandler> channels) {
        for (ReturnsHandler channel : channels) {
            for (ReturnRequest r : channel.pendingReturns()) {
                channel.processReturn(r);
                backoffice.markRefunded(r);
            }
        }
    }
}
