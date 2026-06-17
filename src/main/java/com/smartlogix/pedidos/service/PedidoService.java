package com.smartlogix.pedidos.service;

import com.smartlogix.pedidos.dto.PedidoDTO;
import com.smartlogix.pedidos.model.ItemPedido;
import com.smartlogix.pedidos.model.Pedido;
import com.smartlogix.pedidos.repository.PedidoRepository;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Service
public class PedidoService {

    private final PedidoRepository pedidoRepository;
    private final RestTemplate restTemplate;
    private final KafkaTemplate<String, Object> kafkaTemplate;

    @Value("${services.inventario-url}")
    private String inventarioUrl;

    @Value("${services.envios-url}")
    private String enviosUrl;

    public PedidoService(PedidoRepository pedidoRepository,
                         RestTemplate restTemplate,
                         KafkaTemplate<String, Object> kafkaTemplate) {
        this.pedidoRepository = pedidoRepository;
        this.restTemplate = restTemplate;
        this.kafkaTemplate = kafkaTemplate;
    }

    public List<Pedido> listarTodos() {
        return pedidoRepository.findAll();
    }

    public Pedido buscarPorId(Long id) {
        return pedidoRepository.findById(id)
            .orElseThrow(() -> new RuntimeException("Pedido no encontrado: " + id));
    }

    @Transactional
    public Pedido crearPedido(PedidoDTO dto) {
        // Crear pedido en BD
        Pedido pedido = new Pedido();
        pedido.setEmailCliente(dto.getEmailCliente());
        pedido.setDireccionEntrega(dto.getDireccionEntrega());
        pedido.setEstado(Pedido.EstadoPedido.PENDIENTE);

        BigDecimal total = BigDecimal.ZERO;
        for (var itemDto : dto.getItems()) {
            ItemPedido item = new ItemPedido();
            item.setSkuProducto(itemDto.getSku());
            item.setNombreProducto(itemDto.getNombre());
            item.setCantidad(itemDto.getCantidad());
            item.setPrecioUnitario(itemDto.getPrecioUnitario());
            item.setPedido(pedido);
            pedido.getItems().add(item);
            total = total.add(itemDto.getPrecioUnitario().multiply(BigDecimal.valueOf(itemDto.getCantidad())));
        }
        pedido.setTotal(total);
        Pedido guardado = pedidoRepository.save(pedido);

        // Reservar stock
        try {
            for (var item : dto.getItems()) {
                restTemplate.postForObject(
                    inventarioUrl + "/api/inventario/productos/" + item.getSku()
                        + "/reservar?cantidad=" + item.getCantidad(),
                    null, Object.class
                );
            }
        } catch (Exception e) {
            guardado.setEstado(Pedido.EstadoPedido.CANCELADO);
            pedidoRepository.save(guardado);
            throw new RuntimeException("Error reservando stock: " + e.getMessage());
        }

        asignarTransportistaConCircuitBreaker(guardado, dto);

        // Publicar evento Kafka
        guardado.setEstado(Pedido.EstadoPedido.CONFIRMADO);
        Pedido confirmado = pedidoRepository.save(guardado);

        kafkaTemplate.send("pedido.confirmado", Map.of(
            "pedidoId", confirmado.getId(),
            "emailCliente", confirmado.getEmailCliente(),
            "total", confirmado.getTotal(),
            "estado", confirmado.getEstado().name()
        ));
        System.out.println("📤 Evento 'pedido.confirmado' publicado para pedido #" + confirmado.getId());

        return confirmado;
    }

    @CircuitBreaker(name = "ms-envios", fallbackMethod = "fallbackAsignarTransportista")
    private void asignarTransportistaConCircuitBreaker(Pedido pedido, PedidoDTO dto) {
        String region = dto.getRegion() != null ? dto.getRegion() : "Metropolitana";
        String tipoEnvio = dto.getTipoEnvio() != null ? dto.getTipoEnvio() : "ECONOMICO";

        restTemplate.postForObject(
            enviosUrl + "/api/envios/asignar"
                + "?pedidoId=" + pedido.getId()
                + "&direccion=" + pedido.getDireccionEntrega()
                + "&tipoEnvio=" + tipoEnvio
                + "&region=" + region
                + "&pesoKg=5.0",
            null, Object.class
        );
        pedido.setEstado(Pedido.EstadoPedido.EN_ENVIO);
        System.out.println("✅ Transportista asignado para pedido #" + pedido.getId()
            + " | Región: " + region + " | Tipo: " + tipoEnvio);
    }

    private void fallbackAsignarTransportista(Pedido pedido, PedidoDTO dto, Exception ex) {
        pedido.setEstado(Pedido.EstadoPedido.PENDIENTE_ENVIO);
        pedidoRepository.save(pedido);
        System.out.println("⚡ Circuit Breaker activado: ms-envíos no disponible. "
            + "Pedido #" + pedido.getId() + " → PENDIENTE_ENVIO");
    }

    @Transactional
    public Pedido actualizarEstado(Long id, Pedido.EstadoPedido nuevoEstado) {
        Pedido pedido = buscarPorId(id);
        pedido.setEstado(nuevoEstado);
        return pedidoRepository.save(pedido);
    }
}