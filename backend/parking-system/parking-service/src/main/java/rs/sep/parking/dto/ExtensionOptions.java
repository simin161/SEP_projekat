package rs.sep.parking.dto;

/**
 * What the driver can choose: from one step up to {@code maxMinutes}, in whole steps.
 *
 * @param pendingOrder an extension already waiting for payment, or null. While there is one, no other can be
 *                     started ({@code maxMinutes} is 0), but the driver can still go on and pay it.
 */
public record ExtensionOptions(int stepMinutes, int maxMinutes, ParkingOrderResponse pendingOrder) {
}
