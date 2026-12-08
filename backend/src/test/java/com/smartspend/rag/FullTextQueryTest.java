package com.smartspend.rag;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class FullTextQueryTest {

    private final QueryExpander expander = new QueryExpander();

    @Test
    void dropsStopWordsAndBuildsAnOrQuery() {
        assertThat(FullTextQuery.orLexemes("how much did I spend on dining in March 2025"))
                .isEqualTo("spend | dining | march | 2025");
    }

    @Test
    void expanderAddsTheCanonicalCategoryAlreadyInTheTaxonomy() {
        String expanded = expander.expand("restaurants spending in March 2025");
        assertThat(expanded).contains("Dining");
        assertThat(FullTextQuery.orLexemes(expanded)).contains("dining");
    }

    @Test
    void hardParaphraseWithoutAKnownPhraseIsNotGivenANewCategory() {
        String expanded = expander.expand("brunch and dinner out in March 2025");
        assertThat(expanded).doesNotContain("Dining");
        assertThat(expanded).isEqualTo("brunch and dinner out in March 2025");
    }
}
