package com.uniservice.engagements.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** Casual & contract staff settings ({@code app.engagements.*}). */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.engagements")
public class EngagementProperties {
    /** How many days before an engagement ends the unit head and HR are reminded. */
    private List<Integer> reminderDays = new ArrayList<>(List.of(60, 30, 7));
    /** How far ahead the "expiring" report looks. */
    private int expiringWindowDays = 90;
    /** Whether an engagement that ends without renewal disables the person's login, as completing a separation does. */
    private boolean deactivateOnExpiry = true;
}
