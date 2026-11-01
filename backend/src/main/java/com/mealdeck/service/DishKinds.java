package com.mealdeck.service;

import java.util.regex.Pattern;

/** Food or drink, for the per-slot limits. Same rule as the frontend's
 * isDrink (components/student/browse.js): the category ("Cold Beverages",
 * "Chai Nagri"), or the dish name when there's no category. A dish's own
 * MenuItem.drink setting overrides it. */
public final class DishKinds {

    private static final Pattern DRINK_WORDS = Pattern.compile(
            "beverage|drink|shake|juice|coffee|chai|\\btea\\b|soda|lassi|mojito|smoothie|cooler|frappe|lemonade|water|cola|coke|pepsi|sprite|latte|cappuccino|espresso|milk",
            Pattern.CASE_INSENSITIVE);

    private DishKinds() {
    }

    public static boolean looksLikeDrink(String category, String name) {
        if (category != null && !category.isBlank()) {
            return DRINK_WORDS.matcher(category).find();
        }
        return name != null && DRINK_WORDS.matcher(name).find();
    }
}
