package com.omnistock.orderservice;

import com.omnistock.orderservice.client.InventoryClient;
import com.omnistock.orderservice.controller.OrderController;
import com.omnistock.orderservice.model.Order;
import com.omnistock.orderservice.repository.OrderRepository;
import feign.FeignException;
import feign.Request;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderControllerUnitTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private InventoryClient inventoryClient;

    @InjectMocks
    private OrderController orderController;

    private Request dummyFeignRequest(Long productId) {
        return Request.create(
                Request.HttpMethod.PUT,
                "/inventory/product/" + productId + "/deduct",
                Collections.emptyMap(),
                null,
                StandardCharsets.UTF_8,
                null
        );
    }

    @Test
    void placeOrder_whenStockEnough_shouldConfirmAndSaveOrder() {
        Order request = new Order(1L, "Laptop Pro", 2, null);
        doNothing().when(inventoryClient).deductStock(1L, 2);
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> {
            Order saved = inv.getArgument(0);
            saved.setId(10L);
            return saved;
        });

        ResponseEntity<?> response = orderController.placeOrder(request);

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        Order body = assertInstanceOf(Order.class, response.getBody());
        assertEquals(10L, body.getId());
        assertEquals("CONFIRMED", body.getStatus());
        verify(inventoryClient).deductStock(1L, 2);
        verify(orderRepository).save(request);
    }

    @Test
    void placeOrder_whenStockNotEnough_shouldRejectWithInsufficientStock() {
        Order request = new Order(1L, "Laptop Pro", 500, null);
        FeignException badRequest = new FeignException.BadRequest(
                "Insufficient stock", dummyFeignRequest(1L), null, null);
        doThrow(badRequest).when(inventoryClient).deductStock(1L, 500);
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        ResponseEntity<?> response = orderController.placeOrder(request);

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        Order body = assertInstanceOf(Order.class, response.getBody());
        assertEquals("REJECTED - Insufficient stock", body.getStatus());
        verify(orderRepository).save(request);
    }

    @Test
    void placeOrder_whenProductMissingInInventory_shouldRejectAsNotFound() {
        Order request = new Order(99L, "Unknown", 1, null);
        FeignException notFound = new FeignException.NotFound(
                "Not found", dummyFeignRequest(99L), null, null);
        doThrow(notFound).when(inventoryClient).deductStock(99L, 1);
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        ResponseEntity<?> response = orderController.placeOrder(request);

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        Order body = assertInstanceOf(Order.class, response.getBody());
        assertEquals("REJECTED - Product not found in inventory", body.getStatus());
    }

    @Test
    void placeOrder_whenInventoryServiceUnavailable_shouldMarkFailed() {
        Order request = new Order(2L, null, 3, null);
        doThrow(new RuntimeException("Connection refused")).when(inventoryClient).deductStock(2L, 3);
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        ResponseEntity<?> response = orderController.placeOrder(request);

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        Order body = assertInstanceOf(Order.class, response.getBody());
        assertEquals("Product #2", body.getProductName());
        assertEquals("FAILED - Unable to connect to Inventory Service", body.getStatus());
    }

    @Test
    void placeOrder_withInvalidPayloadOrQuantity_shouldReturn400WithoutCallingInventory() {
        ResponseEntity<?> nullResp = orderController.placeOrder(null);
        assertEquals(HttpStatus.BAD_REQUEST, nullResp.getStatusCode());

        ResponseEntity<?> badProd = orderController.placeOrder(new Order(0L, "Item", 1, null));
        assertEquals(HttpStatus.BAD_REQUEST, badProd.getStatusCode());

        ResponseEntity<?> badQty = orderController.placeOrder(new Order(1L, "Item", 0, null));
        assertEquals(HttpStatus.BAD_REQUEST, badQty.getStatusCode());

        verifyNoInteractions(inventoryClient);
        verify(orderRepository, never()).save(any());
    }

    @Test
    void getAllAndGetById_shouldReturnExpectedResponses() {
        Order order = new Order(1L, "Mouse", 1, "CONFIRMED");
        order.setId(5L);
        when(orderRepository.findAll()).thenReturn(List.of(order));
        when(orderRepository.findById(5L)).thenReturn(Optional.of(order));
        when(orderRepository.findById(99L)).thenReturn(Optional.empty());

        List<Order> all = orderController.getAllOrders();
        assertEquals(1, all.size());

        ResponseEntity<?> found = orderController.getOrderById(5L);
        assertEquals(HttpStatus.OK, found.getStatusCode());
        assertEquals(order, found.getBody());

        ResponseEntity<?> missing = orderController.getOrderById(99L);
        assertEquals(HttpStatus.NOT_FOUND, missing.getStatusCode());
        Map<?, ?> err = assertInstanceOf(Map.class, missing.getBody());
        assertTrue(err.get("error").toString().contains("99"));
    }
}
