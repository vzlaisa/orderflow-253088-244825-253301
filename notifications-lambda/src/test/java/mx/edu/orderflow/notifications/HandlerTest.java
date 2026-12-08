package mx.edu.orderflow.notifications;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class HandlerTest {

    @Test
    void respondsConfirmationWithDirectEvent() {
        // Arrange
        var handler = new Handler();
        Map<String, Object> event = Map.of("orderId", "1001", "customerId", "c-1");
        // Act
        var response = handler.handleRequest(event);
        // Assert
        assertEquals("1001", response.get("orderId"));
        assertEquals("c-1", response.get("customerId"));
        assertEquals("Order 1001 confirmed", response.get("message"));
    }

    @Test
    void respondsConfirmationWithQueryStringEvent() {
        // Arrange
        var handler = new Handler();
        Map<String, Object> event = Map.of(
                "queryStringParameters", Map.of("orderId", "2002", "customerId", "c-2"));
        // Act
        var response = handler.handleRequest(event);
        // Assert
        assertEquals("2002", response.get("orderId"));
        assertEquals("c-2", response.get("customerId"));
        assertEquals("Order 2002 confirmed", response.get("message"));
    }

    @Test
    void includesDefaultVersionWhenEnvironmentVariableIsMissing() {
        // Arrange
        var handler = new Handler();
        Map<String, Object> event = Map.of("orderId", "1001", "customerId", "c-1");
        // Act
        var response = handler.handleRequest(event);
        // Assert
        assertTrue(response.containsKey("version"));
    }

    @Test
    void acceptsEventWithoutCustomerId() {
        // Arrange
        var handler = new Handler();
        Map<String, Object> event = Map.of("orderId", "1001");
        // Act
        var response = handler.handleRequest(event);
        // Assert
        assertEquals("1001", response.get("orderId"));
        assertEquals("null", response.get("customerId"));
    }

    @Test
    void rejectsEventWithoutOrderId() {
        // Arrange
        var handler = new Handler();
        Map<String, Object> event = Map.of("customerId", "c-1");
        // Act
        var exception = assertThrows(IllegalArgumentException.class, () -> handler.handleRequest(event));
        // Assert
        assertEquals("orderId required", exception.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void rejectsBlankOrderId(String orderId) {
        // Arrange
        var handler = new Handler();
        Map<String, Object> event = Map.of("orderId", orderId, "customerId", "c-1");
        // Act
        var exception = assertThrows(IllegalArgumentException.class, () -> handler.handleRequest(event));
        // Assert
        assertEquals("orderId required", exception.getMessage());
    }
}