package com.smartlogix.pedidos.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;
import java.util.List;

@Data
public class PedidoDTO {

    @NotBlank
    private String emailCliente;

    @NotBlank
    private String direccionEntrega;

    private String region = "Metropolitana";

    private String tipoEnvio = "ECONOMICO";

    @NotEmpty
    private List<ItemPedidoDTO> items;
}