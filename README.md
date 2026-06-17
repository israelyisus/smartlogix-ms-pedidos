# SmartLogix — ms-pedidos

Microservicio de gestión de pedidos. Orquesta la creación de pedidos, coordinando la reserva de stock en inventario y la asignación de transportista en envíos.

## Tecnologías

- Java 17
- Spring Boot 3.5.14
- Spring Data JPA
- PostgreSQL
- Apache Kafka
- Resilience4j (Circuit Breaker)
- JUnit 5 + Mockito

## Patrones de diseño implementados

- **Facade** — `facade/PedidoFacade.java` expone un único método `procesarPedido()` que oculta toda la complejidad interna: reserva de stock, asignación de transportista, publicación en Kafka y manejo de fallos.
- **Circuit Breaker** — protege la llamada a `ms-envios`. Si el servicio falla, el pedido no se cancela sino que queda en estado `PENDIENTE_ENVIO` para reintento posterior.
- **Saga Pattern** — coordina transacciones distribuidas entre `ms-pedidos`, `ms-inventario` y `ms-envios`, aplicando compensación (cancelar pedido) si la reserva de stock falla.

## Requisitos

- Java 17 (JDK)
- Maven (incluido como `mvnw`)
- PostgreSQL y Kafka corriendo (recomendado usar Docker Compose desde el repositorio principal)

## Configuración

```yaml
spring:
  datasource:
    url: jdbc:postgresql://localhost:5434/db_pedidos
    username: smartlogix
    password: smartlogix123
  kafka:
    bootstrap-servers: localhost:9092

services:
  inventario-url: http://localhost:8081
  envios-url: http://localhost:8083
```

## Instalación y ejecución

```bash
./mvnw clean install
./mvnw spring-boot:run
```

El microservicio queda disponible en `http://localhost:8082`.

## Cómo ejecutar las pruebas

```bash
./mvnw test
```

Se ejecutan 6 pruebas unitarias sobre `PedidoService`, incluyendo el comportamiento del Circuit Breaker cuando `ms-envios` no responde.

## Endpoints principales

| Método | Endpoint | Descripción |
|--------|----------|-------------|
| GET | `/api/pedidos` | Lista todos los pedidos |
| GET | `/api/pedidos/{id}` | Busca un pedido por ID |
| POST | `/api/pedidos` | Crea un nuevo pedido (Facade completa el flujo) |
| PATCH | `/api/pedidos/{id}/estado` | Actualiza el estado del pedido |

## Estructura del proyecto

```
ms-pedidos/
├── src/main/java/com/smartlogix/pedidos/
│   ├── controller/      PedidoController
│   ├── facade/            PedidoFacade (Facade)
│   ├── service/           PedidoService (Circuit Breaker + Saga)
│   ├── model/              Pedido, ItemPedido (entidades JPA)
│   ├── repository/        PedidoRepository
│   └── dto/                 PedidoDTO, ItemPedidoDTO
├── src/test/java/com/smartlogix/pedidos/
│   └── PedidoServiceTest.java
├── Dockerfile
└── pom.xml
```
