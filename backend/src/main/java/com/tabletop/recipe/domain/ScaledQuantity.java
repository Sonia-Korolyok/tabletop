package com.tabletop.recipe.domain;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;

/**
 * value: rounded number for math (grocery list), maxValue: upper bound for ranges (optional),
 * display: what the user sees ("1 ½", "250", "4–6"),
 * approximate: true if rounding changed the value noticeably, UI shows "≈".
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ScaledQuantity(BigDecimal value, BigDecimal maxValue, String display, boolean approximate) {

    public ScaledQuantity(BigDecimal value, String display, boolean approximate) {
        this(value, null, display, approximate);
    }
}
