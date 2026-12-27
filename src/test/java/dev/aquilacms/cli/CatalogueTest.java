package dev.aquilacms.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Properties;

import org.junit.jupiter.api.Test;

class CatalogueTest {

    private final Catalogue catalogue = Catalogue.load();

    @Test
    void itSaysWhichAquilaVersionSitesAreBuiltOn() {
        assertThat(catalogue.aquilaVersion()).isEqualTo("0.1.0-SNAPSHOT");
    }

    @Test
    void itKnowsThePagesModule() {
        assertThat(catalogue.module("page")).contains(new Catalogue.Module(
                "page", "dev.aquila-cms", "aquila-page", "0.1.0-SNAPSHOT", "aquila-page.version"));
    }

    @Test
    void anUnknownModuleIsNotThere() {
        assertThat(catalogue.module("nope")).isEmpty();
    }

    @Test
    void itListsTheModules() {
        assertThat(catalogue.moduleNames()).containsExactly("page");
    }

    @Test
    void aMissingAquilaVersionIsAFaultThatNamesTheKey() {
        assertThatThrownBy(() -> new Catalogue(new Properties()).aquilaVersion())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("aquila.version");
    }

    @Test
    void aModuleWithALineMissingOrEmptyIsAFaultThatNamesTheKey() {
        Properties properties = new Properties();
        properties.setProperty("module.shop.artifactId", "aquila-shop");
        properties.setProperty("module.shop.version", " ");
        Catalogue broken = new Catalogue(properties);

        assertThatThrownBy(() -> broken.module("shop"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("module.shop.groupId");

        properties.setProperty("module.shop.groupId", "com.acme");
        assertThatThrownBy(() -> broken.module("shop"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("module.shop.version");
    }
}
