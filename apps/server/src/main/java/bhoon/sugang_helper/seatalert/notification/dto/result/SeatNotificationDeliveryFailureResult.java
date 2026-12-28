package bhoon.sugang_helper.seatalert.notification.dto.result;

public record SeatNotificationDeliveryFailureResult(boolean settled, boolean deadLettered, int attempts,
                                                    boolean cancelled) {

    public SeatNotificationDeliveryFailureResult(boolean settled, boolean deadLettered, int attempts) {
        this(settled, deadLettered, attempts, false);
    }

    public static SeatNotificationDeliveryFailureResult stale() {
        return new SeatNotificationDeliveryFailureResult(false, false, 0);
    }
}
