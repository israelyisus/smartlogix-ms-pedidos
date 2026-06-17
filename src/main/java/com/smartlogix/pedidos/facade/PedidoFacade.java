package com.smartlogix.pedidos.facade;

import com.smartlogix.pedidos.dto.PedidoDTO;
import com.smartlogix.pedidos.model.Pedido;
import com.smartlogix.pedidos.service.PedidoService;
import org.springframework.stereotype.Component;

@Component
public class PedidoFacade {

    private final PedidoService pedidoService;

    public PedidoFacade(PedidoService pedidoService) {
        this.pedidoService = pedidoService;
    }
    public Pedido procesarPedido(PedidoDTO dto) {
        System.out.println("🏛️ Iniciando procesamiento de pedido para: "
            + dto.getEmailCliente());
        System.out.println("🏛️ Región: " + dto.getRegion()
            + " | Tipo envío: " + dto.getTipoEnvio());

        Pedido resultado = pedidoService.crearPedido(dto);

        System.out.println("🏛️ Pedido procesado. ID: " + resultado.getId()
            + " | Estado: " + resultado.getEstado());
        return resultado;
    }

    public Pedido consultarPedido(Long id) {
        System.out.println("🏛️ Consultando pedido ID: " + id);
        return pedidoService.buscarPorId(id);
    }

    public Pedido actualizarEstadoPedido(Long id, Pedido.EstadoPedido estado) {
        System.out.println("🏛️ Actualizando estado pedido ID: " + id + " → " + estado);
        return pedidoService.actualizarEstado(id, estado);
    }
}