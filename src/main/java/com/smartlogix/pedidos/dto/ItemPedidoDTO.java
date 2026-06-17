package com.smartlogix.pedidos.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class ItemPedidoDTO {

    @NotBlank
    private String sku;

    @NotBlank
    private String nombre;

    @Min(1)
    private Integer cantidad;

    private BigDecimal precioUnitario;
}
