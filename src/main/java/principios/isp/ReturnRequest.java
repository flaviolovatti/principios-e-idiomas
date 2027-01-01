package principios.isp;

/** Uma reclamação de devolução aberta pelo comprador num marketplace. */
public record ReturnRequest(String id, String channel, String orderId, long amountCents) {
}
