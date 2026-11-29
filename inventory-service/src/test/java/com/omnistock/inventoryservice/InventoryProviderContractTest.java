package com.omnistock.inventoryservice;

import com.omnistock.inventoryservice.model.Inventory;
import com.omnistock.inventoryservice.repository.InventoryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class InventoryProviderContractTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private InventoryRepository inventoryRepository;

    @BeforeEach
    void setUp() {
        inventoryRepository.deleteAll();
    }

    @Test
    void deductStock_contractSuccess_returns200WithExpectedJsonFieldsAndTypes() throws Exception {
        inventoryRepository.save(new Inventory(101L, "Laptop Pro 15", 50, 10));

        mockMvc.perform(put("/inventory/product/101/deduct")
                        .param("quantity", "5"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.id", isA(Number.class)))
                .andExpect(jsonPath("$.productId", allOf(isA(Number.class), is(101))))
                .andExpect(jsonPath("$.productName", allOf(isA(String.class), is("Laptop Pro 15"))))
                .andExpect(jsonPath("$.stockQuantity", allOf(isA(Number.class), is(45))))
                .andExpect(jsonPath("$.lowStockThreshold", allOf(isA(Number.class), is(10))))
                .andExpect(jsonPath("$.lowStock", allOf(isA(Boolean.class), is(false))));
    }

    @Test
    void deductStock_contractInsufficientStock_returns400WithErrorShape() throws Exception {
        inventoryRepository.save(new Inventory(102L, "Wireless Mouse", 3, 5));

        mockMvc.perform(put("/inventory/product/102/deduct")
                        .param("quantity", "10"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.error", allOf(isA(String.class), containsString("Insufficient stock"))))
                .andExpect(jsonPath("$.error", containsString("product ID: 102")))
                .andExpect(jsonPath("$.timestamp", isA(Number.class)));
    }

    @Test
    void deductStock_contractProductNotFound_returns404WithErrorShape() throws Exception {
        mockMvc.perform(put("/inventory/product/9999/deduct")
                        .param("quantity", "1"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.error", allOf(isA(String.class), containsString("Inventory not found"))))
                .andExpect(jsonPath("$.error", containsString("9999")))
                .andExpect(jsonPath("$.timestamp", isA(Number.class)));
    }
}
