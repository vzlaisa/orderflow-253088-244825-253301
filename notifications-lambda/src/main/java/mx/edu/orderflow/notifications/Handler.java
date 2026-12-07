package mx.edu.orderflow.notifications;

import java.util.Map;

/**
 * Punto de entrada de AWS Lambda. Recibe el evento, delega la lógica en
 * NotificationService y regresa la confirmación como un mapa (Lambda lo convierte a JSON).
 */
public class Handler {

    private final NotificationService service = new NotificationService();

    @SuppressWarnings("unchecked")
    public Map<String, Object> handleRequest(Map<String, Object> event) {
        // Leer el evento que viene del aws
        Map<String, Object> datos = event;
        if (event.get("queryStringParameters") instanceof Map) {
            datos = (Map<String, Object>) event.get("queryStringParameters");
        }

        String orderId = texto(datos.get("orderId"));
        String customerId = texto(datos.get("customerId"));

        // Llamar al service
        NotificationMessage mensaje = service.confirmation(orderId, customerId);

        // Regresar la respuesta
        return Map.of("orderId", mensaje.orderId(), "customerId", String.valueOf(mensaje.customerId()), "message", mensaje.message(), "version", System.getenv().getOrDefault("APP_VERSION", "manual"));
    }

    private static String texto(Object valor) {
        return valor == null ? null : valor.toString();
    }
}