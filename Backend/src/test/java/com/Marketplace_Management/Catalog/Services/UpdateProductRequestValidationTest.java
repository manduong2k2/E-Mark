package com.Marketplace_Management.Catalog.Services;

import static org.junit.jupiter.api.Assertions.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.Marketplace_Management.Catalog.DTOs.Requests.Product.UpdateProductRequest;
import com.Marketplace_Management.Catalog.DTOs.Requests.Product.UpdateProductRequest.UpdateProductAttributeRequest;
import com.Marketplace_Management.Catalog.DTOs.Requests.Product.UpdateProductRequest.UpdateProductAttributeValueRequest;
import com.Marketplace_Management.Catalog.DTOs.Requests.Product.UpdateProductRequest.UpdateProductVariantRequest;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

class UpdateProductRequestValidationTest {
    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setupValidation() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidation() {
        factory.close();
    }

    @Test
    void rejectsDuplicateVariantCombinationsRegardlessOfMapOrder() {
        Map<String, String> first = new LinkedHashMap<>();
        first.put("color", "Black");
        first.put("ram", "8GB");
        Map<String, String> second = new LinkedHashMap<>();
        second.put("ram", "8GB");
        second.put("color", "Black");

        var request = request(variant(first), variant(second));
        var violations = validator.validateProperty(request, "uniqueVariantAttributeValues");

        assertEquals(1, violations.size());
        assertEquals("Each variant must have a unique option combination",
                violations.iterator().next().getMessage());
    }

    @Test
    void acceptsDistinctCombinationsThatShareAnOptionValue() {
        var request = request(
                variant(Map.of("color", "Black", "ram", "8GB")),
                variant(Map.of("color", "Black", "ram", "16GB")));

        assertTrue(validator.validateProperty(request, "uniqueVariantAttributeValues").isEmpty());
    }

    @Test
    void includesTheAttributeCodeWhenComparingCombinations() {
        var request = request(
                variant(Map.of("color", "Black", "finish", "White")),
                variant(Map.of("color", "White", "finish", "Black")));

        assertTrue(validator.validateProperty(request, "uniqueVariantAttributeValues").isEmpty());
    }

    @Test
    void allowsOmittedAndEmptyMappingsForExistingUpdateFlows() {
        var request = new UpdateProductRequest();
        assertTrue(validator.validateProperty(request, "uniqueVariantAttributeValues").isEmpty());
        request.setVariants(List.of());
        assertTrue(validator.validateProperty(request, "uniqueVariantAttributeValues").isEmpty());
        request.setVariants(List.of(variant(null), variant(null), variant(Map.of()), variant(Map.of())));
        assertTrue(validator.validateProperty(request, "uniqueVariantAttributeValues").isEmpty());
    }

    @Test
    void rejectsDuplicateValueNamesWithinOneAttributeEvenWithDifferentIds() {
        var attribute = attribute("color", "Black", "Black");

        var violations = validator.validate(attribute);

        assertEquals(1, violations.size());
        assertEquals("values", violations.iterator().next().getPropertyPath().toString());
        assertEquals("Each option value must be unique", violations.iterator().next().getMessage());
    }

    @Test
    void acceptsUniqueNamesAndTheSameNameInDifferentAttributes() {
        assertTrue(validator.validate(attribute("color", "Black", "White")).isEmpty());
        assertTrue(validator.validate(attribute("finish", "Black", "White")).isEmpty());
    }

    private UpdateProductVariantRequest variant(Map<String, String> selections) {
        var variant = new UpdateProductVariantRequest();
        variant.setAttributeValues(selections);
        return variant;
    }

    private UpdateProductRequest request(UpdateProductVariantRequest... variants) {
        var request = new UpdateProductRequest();
        request.setVariants(List.of(variants));
        return request;
    }

    private UpdateProductAttributeRequest attribute(String code, String... names) {
        var attribute = new UpdateProductAttributeRequest();
        attribute.setCode(code);
        attribute.setName(code);
        var values = new java.util.ArrayList<UpdateProductAttributeValueRequest>();
        for (int i = 0; i < names.length; i++) {
            var value = new UpdateProductAttributeValueRequest();
            value.setId((long) i + 1);
            value.setValue(names[i]);
            values.add(value);
        }
        attribute.setValues(values);
        return attribute;
    }
}
