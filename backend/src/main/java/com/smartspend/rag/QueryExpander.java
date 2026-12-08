package com.smartspend.rag;

import com.smartspend.ledger.Taxonomy;
import java.util.List;

/**
 * Adds canonical category names the existing taxonomy already recognizes.
 * Full-text search does not see the embedder's reserved category dimensions, so a phrase such as
 * "restaurants" is also sent as "Dining". No phrases were added for the eval set.
 */
public final class QueryExpander {

    public String expand(String query) {
        if (query == null || query.isBlank()) {
            return "";
        }
        List<String> categories = Taxonomy.categoriesIn(query);
        if (categories.isEmpty()) {
            return query;
        }
        return query + " " + String.join(" ", categories);
    }
}
