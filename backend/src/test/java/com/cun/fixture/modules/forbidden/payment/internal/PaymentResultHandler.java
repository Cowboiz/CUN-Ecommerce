package com.cun.fixture.modules.forbidden.payment.internal;

import com.cun.fixture.modules.forbidden.order.OrderApi;

/** Uses only the public API and creates no cycle. Still wrong: payment must publish an event instead. */
class PaymentResultHandler {

    void succeeded(OrderApi orders, long orderId) {
        orders.markPaid(orderId);
    }
}
