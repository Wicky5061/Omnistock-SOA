package com.omnistock.productservice;

import com.omnistock.productservice.controller.ProductController;
import com.omnistock.productservice.model.Product;
import com.omnistock.productservice.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductControllerUnitTest {

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private ProductController productController;

    @Test
    void getAllProducts_shouldReturnAllFromRepository() {
        Product p1 = new Product("Laptop", "LAP-1", new BigDecimal("999.99"), "Electronics", 10);
        when(productRepository.findAll()).thenReturn(List.of(p1));

        List<Product> products = productController.getAllProducts();

        assertEquals(1, products.size());
        assertEquals("LAP-1", products.get(0).getSku());
    }

    @Test
    void getProductById_whenExistsAndMissing_shouldReturn200Or404() {
        Product p = new Product("Mouse", "MOU-1", new BigDecimal("25.00"), "Accessories", 40);
        p.setId(3L);
        when(productRepository.findById(3L)).thenReturn(Optional.of(p));
        when(productRepository.findById(99L)).thenReturn(Optional.empty());

        ResponseEntity<?> okResp = productController.getProductById(3L);
        assertEquals(HttpStatus.OK, okResp.getStatusCode());
        assertEquals(p, okResp.getBody());

        ResponseEntity<?> notFoundResp = productController.getProductById(99L);
        assertEquals(HttpStatus.NOT_FOUND, notFoundResp.getStatusCode());
    }

    @Test
    void createProduct_whenValid_shouldClearIdAndSave() {
        Product payload = new Product("Monitor", "MON-1", new BigDecimal("350.00"), "Electronics", 12);
        payload.setId(999L);
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> {
            Product saved = inv.getArgument(0);
            assertNull(saved.getId());
            saved.setId(1L);
            return saved;
        });

        ResponseEntity<?> response = productController.createProduct(payload);

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        Product body = assertInstanceOf(Product.class, response.getBody());
        assertEquals(1L, body.getId());
        verify(productRepository).save(payload);
    }

    @Test
    void createProduct_whenInvalid_shouldReturn400WithoutSaving() {
        Product emptySku = new Product("Desk", "   ", new BigDecimal("100.00"), "Office", 5);
        ResponseEntity<?> resp1 = productController.createProduct(emptySku);
        assertEquals(HttpStatus.BAD_REQUEST, resp1.getStatusCode());
        Map<?, ?> err1 = assertInstanceOf(Map.class, resp1.getBody());
        assertTrue(err1.get("error").toString().contains("SKU"));

        Product negQty = new Product("Desk", "DSK-1", new BigDecimal("100.00"), "Office", -1);
        ResponseEntity<?> resp2 = productController.createProduct(negQty);
        assertEquals(HttpStatus.BAD_REQUEST, resp2.getStatusCode());

        verify(productRepository, never()).save(any());
    }

    @Test
    void updateProduct_whenExistsAndMissing_shouldBehaveCorrectly() {
        Product existing = new Product("Old", "SKU-1", new BigDecimal("10.00"), "Cat", 2);
        existing.setId(1L);
        Product update = new Product("New", "SKU-2", new BigDecimal("20.00"), "Cat2", 8);

        when(productRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(productRepository.findById(404L)).thenReturn(Optional.empty());
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

        ResponseEntity<?> ok = productController.updateProduct(1L, update);
        assertEquals(HttpStatus.OK, ok.getStatusCode());
        Product updated = assertInstanceOf(Product.class, ok.getBody());
        assertEquals("New", updated.getName());
        assertEquals("SKU-2", updated.getSku());
        assertEquals(8, updated.getQuantity());

        ResponseEntity<?> missing = productController.updateProduct(404L, update);
        assertEquals(HttpStatus.NOT_FOUND, missing.getStatusCode());
    }

    @Test
    void deleteProduct_whenExistsAndMissing_shouldReturn204Or404() {
        Product existing = new Product("Temp", "TMP-1", new BigDecimal("5.00"), "Misc", 1);
        existing.setId(7L);
        when(productRepository.findById(7L)).thenReturn(Optional.of(existing));
        when(productRepository.findById(8L)).thenReturn(Optional.empty());

        ResponseEntity<?> deleted = productController.deleteProduct(7L);
        assertEquals(HttpStatus.NO_CONTENT, deleted.getStatusCode());
        verify(productRepository).delete(existing);

        ResponseEntity<?> missing = productController.deleteProduct(8L);
        assertEquals(HttpStatus.NOT_FOUND, missing.getStatusCode());
        verify(productRepository, never()).delete(argThat(p -> !p.equals(existing)));
    }
}
