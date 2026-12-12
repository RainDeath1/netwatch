
package com.netwatch.notification.channel;

import com.netwatch.notification.entity.NotificationJob;
import com.netwatch.notification.enums.NotificationChannel;

public interface NotificationSender {

    NotificationChannel channel();

    void send(NotificationJob job)
            throws NotificationDeliveryException;
}
