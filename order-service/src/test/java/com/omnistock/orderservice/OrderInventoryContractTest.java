package com.omnistock.orderservice;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omnistock.orderservice.client.InventoryClient;
import com.omnistock.orderservice.model.Order;
import com.omnistock.orderservice.repository.OrderRepository;
import com.sun.net.httpserver.HttpServer;
import feign.FeignException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrderInventoryContractTest {

    private static HttpServer mockInventoryServer;
    private static final AtomicInteger stubStatus = new AtomicInteger(200);
    private static final AtomicReference<String> stubBody = new AtomicReference<>("{}");
    private static final AtomicReference<String> lastMethod = new AtomicReference<>();
    private static final AtomicReference<String> lastPath = new AtomicReference<>();
    private static final AtomicReference<String> lastQuery = new AtomicReference<>();

    @DynamicPropertySource
    static void registerInventoryInstance(DynamicPropertyRegistry registry) throws IOException {
        if (mockInventoryServer == null) {
            mockInventoryServer = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            mockInventoryServer.createContext("/inventory", exchange -> {
                lastMethod.set(exchange.getRequestMethod());
                lastPath.set(exchange.getRequestURI().getPath());
                lastQuery.set(exchange.getRequestURI().getRawQuery());

                byte[] bytes = stubBody.get().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(stubStatus.get(), bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            });
            mockInventoryServer.start();
        }
        int port = mockInventoryServer.getAddress().getPort();
        registry.add(
                "spring.cloud.discovery.client.simple.instances.inventory-service[0].uri",
                () -> "http://localhost:" + port
        );
    }

    @AfterAll
    static void stopMockServer() {
        if (mockInventoryServer != null) {
            mockInventoryServer.stop(0);
            mockInventoryServer = null;
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private InventoryClient inventoryClient;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        orderRepository.deleteAll();
        lastMethod.set(null);
        lastPath.set(null);
        lastQuery.set(null);
    }

    @Test
    void placeOrder_whenProviderReturns200Contract_confirmsOrder() throws Exception {
        stubStatus.set(200);
        stubBody.set("""
                {"id":1,"productId":101,"productName":"Laptop Pro 15","stockQuantity":45,"lowStockThreshold":10,"lowStock":false}
                """);

        Order payload = new Order(101L, "Laptop Pro 15", 5, null);

        mockMvc.perform(post("/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.productId", is(101)))
                .andExpect(jsonPath("$.quantity", is(5)))
                .andExpect(jsonPath("$.status", is("CONFIRMED")));

        assertEquals("PUT", lastMethod.get());
        assertEquals("/inventory/product/101/deduct", lastPath.get());
        assertEquals("quantity=5", lastQuery.get());
    }

    @Test
    void placeOrder_whenProviderReturns400InsufficientStockContract_rejectsOrder() throws Exception {
        stubStatus.set(400);
        stubBody.set("""
                {"error":"Insufficient stock for product ID: 102. Available: 3, Requested: 10","timestamp":1700000000000}
                """);

        Order payload = new Order(102L, "Wireless Mouse", 10, null);

        mockMvc.perform(post("/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("REJECTED - Insufficient stock")));

        assertEquals("PUT", lastMethod.get());
        assertEquals("/inventory/product/102/deduct", lastPath.get());
        assertEquals("quantity=10", lastQuery.get());
        assertThrows(FeignException.BadRequest.class, () -> inventoryClient.deductStock(102L, 10));
    }

    @Test
    void placeOrder_whenProviderReturns404NotFoundContract_rejectsOrder() throws Exception {
        stubStatus.set(404);
        stubBody.set("""
                {"error":"Inventory not found for product ID: 9999","timestamp":1700000000000}
                """);

        Order payload = new Order(9999L, "Missing Item", 1, null);

        mockMvc.perform(post("/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("REJECTED - Product not found in inventory")));

        assertEquals("PUT", lastMethod.get());
        assertEquals("/inventory/product/9999/deduct", lastPath.get());
        assertEquals("quantity=1", lastQuery.get());
        assertThrows(FeignException.NotFound.class, () -> inventoryClient.deductStock(9999L, 1));
    }
}
