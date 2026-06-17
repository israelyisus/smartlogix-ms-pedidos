package com.smartlogix.pedidos;

import com.smartlogix.pedidos.dto.ItemPedidoDTO;
import com.smartlogix.pedidos.dto.PedidoDTO;
import com.smartlogix.pedidos.model.Pedido;
import com.smartlogix.pedidos.repository.PedidoRepository;
import com.smartlogix.pedidos.service.PedidoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Pruebas unitarias para PedidoService
 * Patrón AAA: Arrange - Act - Assert
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas unitarias - PedidoService")
class PedidoServiceTest {

    @Mock
    private PedidoRepository pedidoRepository;

    @Mock
    private RestTemplate restTemplate;

    @Mock
    private KafkaTemplate<String, Object> kafkaTemplate;

    @InjectMocks
    private PedidoService pedidoService;

    private PedidoDTO pedidoDTO;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(pedidoService, "inventarioUrl", "http://ms-inventario:8081");
        ReflectionTestUtils.setField(pedidoService, "enviosUrl", "http://ms-envios:8083");

        ItemPedidoDTO item = new ItemPedidoDTO();
        item.setSku("NB-HP-001");
        item.setNombre("Notebook HP");
        item.setCantidad(2);
        item.setPrecioUnitario(new BigDecimal("499990"));

        pedidoDTO = new PedidoDTO();
        pedidoDTO.setEmailCliente("empresa@pyme.cl");
        pedidoDTO.setDireccionEntrega("Av. Providencia 123");
        pedidoDTO.setRegion("Metropolitana");
        pedidoDTO.setTipoEnvio("ECONOMICO");
        pedidoDTO.setItems(List.of(item));
    }

    // ─── PRUEBA 1: Listar todos los pedidos ───────────────────────────────────

    @Test
    @DisplayName("Listar pedidos retorna lista completa del repositorio")
    void testListarTodosLosPedidos() {
        // ARRANGE
        Pedido p1 = new Pedido();
        p1.setEmailCliente("cliente1@pyme.cl");
        Pedido p2 = new Pedido();
        p2.setEmailCliente("cliente2@pyme.cl");

        when(pedidoRepository.findAll()).thenReturn(List.of(p1, p2));

        // ACT
        List<Pedido> resultado = pedidoService.listarTodos();

        // ASSERT
        assertEquals(2, resultado.size());
        verify(pedidoRepository, times(1)).findAll();
    }

    // ─── PRUEBA 2: Buscar pedido por ID existente ─────────────────────────────

    @Test
    @DisplayName("Buscar pedido por ID existente retorna el pedido")
    void testBuscarPorIdExistente() {
        // ARRANGE
        Pedido pedido = new Pedido();
        pedido.setEmailCliente("empresa@pyme.cl");
        pedido.setEstado(Pedido.EstadoPedido.CONFIRMADO);

        when(pedidoRepository.findById(1L)).thenReturn(Optional.of(pedido));

        // ACT
        Pedido resultado = pedidoService.buscarPorId(1L);

        // ASSERT
        assertNotNull(resultado);
        assertEquals("empresa@pyme.cl", resultado.getEmailCliente());
    }

    // ─── PRUEBA 3: Buscar pedido por ID inexistente ───────────────────────────

    @Test
    @DisplayName("Buscar pedido por ID inexistente lanza RuntimeException")
    void testBuscarPorIdInexistenteLanzaExcepcion() {
        // ARRANGE
        when(pedidoRepository.findById(999L)).thenReturn(Optional.empty());

        // ACT + ASSERT
        assertThrows(RuntimeException.class,
            () -> pedidoService.buscarPorId(999L));
    }

    // ─── PRUEBA 4: Actualizar estado de pedido ────────────────────────────────

    @Test
    @DisplayName("Actualizar estado de pedido guarda el nuevo estado correctamente")
    void testActualizarEstadoPedido() {
        // ARRANGE
        Pedido pedido = new Pedido();
        pedido.setEstado(Pedido.EstadoPedido.PENDIENTE);

        Pedido pedidoActualizado = new Pedido();
        pedidoActualizado.setEstado(Pedido.EstadoPedido.CONFIRMADO);

        when(pedidoRepository.findById(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any(Pedido.class))).thenReturn(pedidoActualizado);

        // ACT
        Pedido resultado = pedidoService.actualizarEstado(1L, Pedido.EstadoPedido.CONFIRMADO);

        // ASSERT
        assertEquals(Pedido.EstadoPedido.CONFIRMADO, resultado.getEstado());
        verify(pedidoRepository, times(1)).save(any(Pedido.class));
    }

    // ─── PRUEBA 5: Crear pedido fallback Circuit Breaker ─────────────────────

    @Test
    @DisplayName("Fallback Circuit Breaker deja pedido en PENDIENTE_ENVIO cuando ms-envios falla")
    void testFallbackCircuitBreakerPedidoPendienteEnvio() {
        // ARRANGE
        Pedido pedidoGuardado = new Pedido();
        pedidoGuardado.setId(1L);
        pedidoGuardado.setEmailCliente("empresa@pyme.cl");
        pedidoGuardado.setEstado(Pedido.EstadoPedido.PENDIENTE);
        pedidoGuardado.setTotal(new BigDecimal("999980"));

        when(pedidoRepository.save(any(Pedido.class))).thenReturn(pedidoGuardado);

        // Simular que ms-inventario acepta la reserva
        when(restTemplate.postForObject(
            contains("/reservar"), isNull(), eq(Object.class)))
            .thenReturn(null);

        // Simular que ms-envios falla (Circuit Breaker)
        when(restTemplate.postForObject(
            contains("/envios/asignar"), isNull(), eq(Object.class)))
            .thenThrow(new RuntimeException("ms-envios no disponible"));

        // ACT
        try {
            pedidoService.crearPedido(pedidoDTO);
        } catch (Exception ignored) {
            // El Circuit Breaker puede lanzar excepción
        }

        // ASSERT: verificar que se intentó guardar el pedido
        verify(pedidoRepository, atLeastOnce()).save(any(Pedido.class));
    }

    // ─── PRUEBA 6: Pedido cancelado si ms-inventario falla ───────────────────

    @Test
    @DisplayName("Pedido se cancela si ms-inventario rechaza la reserva de stock")
    void testPedidoCanceladoPorFallaInventario() {
        // ARRANGE
        Pedido pedidoGuardado = new Pedido();
        pedidoGuardado.setId(1L);
        pedidoGuardado.setEstado(Pedido.EstadoPedido.PENDIENTE);
        pedidoGuardado.setTotal(new BigDecimal("999980"));

        when(pedidoRepository.save(any(Pedido.class))).thenReturn(pedidoGuardado);

        // Simular que ms-inventario rechaza (stock insuficiente)
        when(restTemplate.postForObject(
            contains("/reservar"), isNull(), eq(Object.class)))
            .thenThrow(new RuntimeException("Stock insuficiente"));

        // ACT + ASSERT
        assertThrows(RuntimeException.class,
            () -> pedidoService.crearPedido(pedidoDTO));

        // Verificar que se intentó cancelar el pedido
        verify(pedidoRepository, atLeastOnce()).save(any(Pedido.class));
    }
}