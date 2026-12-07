package com.Marketplace_Management.Catalog.Services;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.bind.ServletRequestDataBinder;

import com.Marketplace_Management.Catalog.DTOs.Requests.Product.UpdateProductRequest;

class UpdateProductRequestTest {
    @Test
    void bindsOptionIdsAndVariantMappingsFromMultipartFieldNames() {
        var request = new MockHttpServletRequest();
        request.addParameter("brandId", UUID.randomUUID().toString());
        request.addParameter("replaceAttributes", "true");
        request.addParameter("attributes[0].id", "120");
        request.addParameter("attributes[0].code", "color");
        request.addParameter("attributes[0].name", "Color");
        request.addParameter("attributes[0].removeIcon", "true");
        request.addParameter("attributes[0].values[0].id", "189");
        request.addParameter("attributes[0].values[0].value", "Black");
        request.addParameter("variants[0].price", "10");
        request.addParameter("variants[0].stock", "1");
        request.addParameter("variants[0].attributeValues[color]", "Black");
        var target = new UpdateProductRequest();
        var binder = new ServletRequestDataBinder(target);
        binder.bind(request);
        assertFalse(binder.getBindingResult().hasErrors(), binder.getBindingResult().toString());
        var command = target.validated();
        assertEquals(120L, command.getAttributes().get(0).getId());
        assertEquals(189L, command.getAttributes().get(0).getValues().get(0).getId());
        assertTrue(command.getAttributes().get(0).isRemoveIcon());
        assertEquals(Map.of("color", "Black"), command.getVariants().get(0).getAttributeValues());
    }

    @Test
    void distinguishesRemovingEveryOptionFromAnOlderRequestWithoutOptions() {
        var request = new UpdateProductRequest();
        request.setBrandId(UUID.randomUUID().toString());
        assertNull(request.validated().getAttributes());
        request.setReplaceAttributes(true);
        assertEquals(List.of(), request.validated().getAttributes());
        assertNull(request.validated().getVariants());
    }
}
