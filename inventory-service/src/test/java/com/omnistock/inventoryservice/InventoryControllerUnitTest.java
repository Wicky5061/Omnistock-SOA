package com.omnistock.inventoryservice;

import com.omnistock.inventoryservice.controller.InventoryController;
import com.omnistock.inventoryservice.model.Inventory;
import com.omnistock.inventoryservice.repository.InventoryRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InventoryControllerUnitTest {

    @Mock
    private InventoryRepository inventoryRepository;

    @InjectMocks
    private InventoryController inventoryController;

    @Test
    void deductStock_whenStockSufficient_shouldDeductAndReturnUpdatedInventory() {
        Inventory before = new Inventory(1L, "Laptop Pro", 20, 5);
        Inventory after = new Inventory(1L, "Laptop Pro", 15, 5);
        when(inventoryRepository.findByProductId(1L)).thenReturn(Optional.of(before), Optional.of(after));
        when(inventoryRepository.deductStockByProductId(1L, 5)).thenReturn(1);

        ResponseEntity<?> response = inventoryController.deductStock(1L, 5);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        Inventory body = assertInstanceOf(Inventory.class, response.getBody());
        assertEquals(15, body.getStockQuantity());
        verify(inventoryRepository).deductStockByProductId(1L, 5);
    }

    @Test
    void deductStock_whenStockInsufficient_shouldReturnBadRequestWithoutUpdating() {
        Inventory current = new Inventory(1L, "Laptop Pro", 3, 5);
        when(inventoryRepository.findByProductId(1L)).thenReturn(Optional.of(current));

        ResponseEntity<?> response = inventoryController.deductStock(1L, 10);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        Map<?, ?> body = assertInstanceOf(Map.class, response.getBody());
        assertTrue(body.get("error").toString().contains("Insufficient stock"));
        verify(inventoryRepository, never()).deductStockByProductId(anyLong(), anyInt());
    }

    @Test
    void deductStock_whenConcurrentDeductionFails_shouldReturnBadRequest() {
        Inventory current = new Inventory(1L, "Laptop Pro", 10, 5);
        when(inventoryRepository.findByProductId(1L)).thenReturn(Optional.of(current));
        when(inventoryRepository.deductStockByProductId(1L, 10)).thenReturn(0);

        ResponseEntity<?> response = inventoryController.deductStock(1L, 10);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        Map<?, ?> body = assertInstanceOf(Map.class, response.getBody());
        assertTrue(body.get("error").toString().contains("concurrent order"));
    }

    @Test
    void deductStock_whenInventoryNotFound_shouldReturnNotFound() {
        when(inventoryRepository.findByProductId(99L)).thenReturn(Optional.empty());
        when(inventoryRepository.findById(99L)).thenReturn(Optional.empty());

        ResponseEntity<?> response = inventoryController.deductStock(99L, 1);

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
    }

    @Test
    void restock_whenValid_shouldIncreaseStock() {
        Inventory before = new Inventory(2L, "Mouse", 10, 5);
        Inventory after = new Inventory(2L, "Mouse", 25, 5);
        when(inventoryRepository.findByProductId(2L)).thenReturn(Optional.of(before), Optional.of(after));
        when(inventoryRepository.addStockByProductId(2L, 15)).thenReturn(1);

        ResponseEntity<?> response = inventoryController.restock(2L, 15);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        Inventory body = assertInstanceOf(Inventory.class, response.getBody());
        assertEquals(25, body.getStockQuantity());
        verify(inventoryRepository).addStockByProductId(2L, 15);
    }

    @Test
    void createOrUpdateInventory_shouldCreateNewAndUpdateExisting() {
        Inventory newInv = new Inventory(10L, "Cable", 50, null);
        when(inventoryRepository.findByProductId(10L)).thenReturn(Optional.empty());
        when(inventoryRepository.save(any(Inventory.class))).thenAnswer(inv -> inv.getArgument(0));

        ResponseEntity<?> created = inventoryController.createOrUpdateInventory(newInv);
        assertEquals(HttpStatus.CREATED, created.getStatusCode());
        Inventory createdBody = assertInstanceOf(Inventory.class, created.getBody());
        assertEquals(10, createdBody.getLowStockThreshold());

        Inventory existing = new Inventory(10L, "Cable", 50, 10);
        Inventory update = new Inventory(10L, "USB-C Cable", 80, 15);
        when(inventoryRepository.findByProductId(10L)).thenReturn(Optional.of(existing));

        ResponseEntity<?> updated = inventoryController.createOrUpdateInventory(update);
        assertEquals(HttpStatus.OK, updated.getStatusCode());
        Inventory updatedBody = assertInstanceOf(Inventory.class, updated.getBody());
        assertEquals("USB-C Cable", updatedBody.getProductName());
        assertEquals(80, updatedBody.getStockQuantity());
    }

    @Test
    void getLowStockItems_shouldFilterLowStockOnly() {
        Inventory low = new Inventory(1L, "Keyboard", 4, 10);
        Inventory ok = new Inventory(2L, "Mouse", 50, 10);
        when(inventoryRepository.findAll()).thenReturn(List.of(low, ok));

        List<Inventory> result = inventoryController.getLowStockItems();

        assertEquals(1, result.size());
        assertEquals(1L, result.get(0).getProductId());
    }
}
