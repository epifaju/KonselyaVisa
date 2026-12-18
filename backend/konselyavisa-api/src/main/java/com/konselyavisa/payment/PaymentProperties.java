package com.konselyavisa.payment;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "konselyavisa.payment")
public class PaymentProperties {

    /**
     * Runtime gate for the MOCK provider. Default is off; {@code local}, {@code demo} and
     * {@code test} profiles set this to true. The {@code docker} profile alone does not.
     */
    private boolean mockAllowed = false;

    public boolean isMockAllowed() {
        return mockAllowed;
    }

    public void setMockAllowed(boolean mockAllowed) {
        this.mockAllowed = mockAllowed;
    }
}
