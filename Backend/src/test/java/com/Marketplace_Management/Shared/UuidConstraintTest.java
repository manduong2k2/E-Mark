package com.Marketplace_Management.Shared;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.Marketplace_Management.Shared.Annotation.Rules.Uuid;
import com.Marketplace_Management.Shared.Utils.Helpers.UuidV7;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

class UuidConstraintTest {
    private static ValidatorFactory factory;
    private static Validator validator;

    record Single(@Uuid String id) {}
    record Many(List<@Uuid String> ids) {}
    record CustomMessage(@Uuid(message = "Address ID must be a valid id") String id) {}

    @BeforeAll
    public static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    public static void tearDown() {
        factory.close();
    }

    private boolean valid(String id) {
        return validator.validate(new Single(id)).isEmpty();
    }

    @Test
    void acceptsV7AndLegacyV4() {
        assertTrue(valid(UuidV7.generate().toString()));
        assertTrue(valid(UUID.randomUUID().toString()));
        assertTrue(valid(UuidV7.generate().toString().toUpperCase(Locale.ROOT)));
        assertTrue(valid(null)); // optional unless combined with @NotNull
    }

    @Test
    void acceptsCorrectedV7SeedId() {
        UUID seededBrandId = UUID.fromString("01a215c5-9147-71ef-93d8-ce15bcce70e4");
        assertEquals(7, seededBrandId.version());
        assertEquals(2, seededBrandId.variant());
        assertTrue(valid(seededBrandId.toString()));
    }

    @Test
    void rejectsOtherVersionsAndInvalidSeedIds() {
        String seededBrandId = "1ef93d8c-e15b-cce7-0e44-518bec8d7f52";
        assertFalse(valid(seededBrandId));
        assertFalse(valid(seededBrandId.toUpperCase(Locale.ROOT)));
        assertFalse(valid("6ba7b810-9dad-11d1-80b4-00c04fd430c8")); // v1
        assertFalse(valid("1ef93d8c-e15b-8ce7-8e44-518bec8d7f52")); // v8
    }

    @Test
    void rejectsNilMalformedAndNonCanonicalIds() {
        for (String id : List.of(
                "00000000-0000-0000-0000-000000000000", "", " ", "not-a-uuid",
                "1-1-1-1-1", "1ef93d8ce15bcce70e44518bec8d7f52",
                "{1ef93d8c-e15b-cce7-0e44-518bec8d7f52}",
                "1ef93d8c-e15b-cce7-0e44-518bec8d7f5g",
                " 1ef93d8c-e15b-cce7-0e44-518bec8d7f52",
                "1ef93d8c-e15b-cce7-0e44-518bec8d7f52 ",
                "1ef93d8c-e15b-cce7-0e44-518bec8d7f52\n")) {
            assertFalse(valid(id), () -> "Unexpectedly accepted: " + id);
        }
        assertEquals("Must be a valid uuid", validator.validate(new Single("x")).iterator().next().getMessage());
        assertEquals("Address ID must be a valid id", validator.validate(new CustomMessage("x")).iterator().next().getMessage());
    }

    @Test
    void worksOnListElements() {
        assertTrue(validator.validate(new Many(List.of(UuidV7.generate().toString()))).isEmpty());
        assertEquals(1, validator.validate(new Many(List.of("1ef93d8c-e15b-cce7-0e44-518bec8d7f52"))).size());
        assertEquals(1, validator.validate(new Many(List.of(UuidV7.generate().toString(), "oops"))).size());
    }
}
