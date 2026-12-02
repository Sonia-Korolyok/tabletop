package com.tabletop.recipe.domain;

import java.math.BigDecimal;

/**
 * Result of parsing one ingredient line.
 * quantity and unit are null when the line has none ("salt to taste").
 * quantityMax is set only for ranges ("2-3 cloves", "чеснок - 2-3 зубчика").
 */
public record ParsedIngredient(BigDecimal quantity, BigDecimal quantityMax, Unit unit, String name, String note) {
}
