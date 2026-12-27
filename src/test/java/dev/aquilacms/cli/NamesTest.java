package dev.aquilacms.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class NamesTest {

    @ParameterizedTest
    @ValueSource(strings = {"shop", "my-site", "site2", "a", "a234567890b234567890c234567890d234567890e234567890"})
    void aGoodSiteNameIsAccepted(String name) {
        assertThatCode(() -> Names.checkSiteName(name)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            My-Site | lower-case letters, digits and hyphens
            2fast   | starting with a letter
            my site | lower-case letters, digits and hyphens
            my_site | lower-case letters, digits and hyphens
            -x      | starting with a letter
            x-      | cannot end with a hyphen
            a--b    | two hyphens in a row
            ''      | is empty
            a234567890b234567890c234567890d234567890e234567890f | at most 50 characters
            """)
    void aBadSiteNameIsRefusedAndToldWhy(String name, String why) {
        assertThatThrownBy(() -> Names.checkSiteName(name))
                .isInstanceOf(UsageError.class)
                .hasMessageContaining(why)
                .hasMessageContaining(name);
    }

    @ParameterizedTest
    @CsvSource({"my-site, My Site", "shop, Shop", "site2, Site2", "the-2nd-shop, The 2nd Shop"})
    void theDisplayNameIsTheSiteNameInWords(String name, String displayName) {
        assertThat(Names.displayName(name)).isEqualTo(displayName);
    }

    @ParameterizedTest
    @CsvSource({"shop, com.example.shop", "my-site, com.example.mysite"})
    void theDefaultPackageIsTheNameWithoutHyphens(String name, String javaPackage) {
        assertThat(Names.defaultPackage(name)).isEqualTo(javaPackage);
    }

    // "in-t" is not a Java word, but is one once its hyphen is gone.
    @ParameterizedTest
    @ValueSource(strings = {"int", "new", "class", "true", "null", "in-t"})
    void aNameThatMakesNoPackageAsksForOne(String name) {
        assertThatThrownBy(() -> Names.defaultPackage(name))
                .isInstanceOf(UsageError.class)
                .hasMessageContaining("Java")
                .hasMessageContaining("--package");
    }

    @ParameterizedTest
    @ValueSource(strings = {"com.acme.shop", "com.acme", "org.acme_2.shop", "javax.shop", "com.java.shop"})
    void aGoodPackageIsAccepted(String javaPackage) {
        assertThatCode(() -> Names.checkPackage(javaPackage)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            shop           | at least two parts
            ''             | at least two parts
            com.acme.2shop | "2shop"
            com.acme.int   | "int"
            com.acme.my-shop | "my-shop"
            com..shop      | empty part
            com.acme.      | empty part
            .com.acme      | empty part
            java.shop      | may begin with "java"
            """)
    void aBadPackageIsRefusedAndToldWhy(String javaPackage, String why) {
        assertThatThrownBy(() -> Names.checkPackage(javaPackage))
                .isInstanceOf(UsageError.class)
                .hasMessageContaining(why)
                .hasMessageContaining(javaPackage);
    }
}
