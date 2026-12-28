package bhoon.sugang_helper.seatalert.api;

import bhoon.sugang_helper.identity.api.notifications.NotificationRecipient;

public interface NotificationOperations {

    void sendAdminTestNotification(NotificationRecipient user);
}
