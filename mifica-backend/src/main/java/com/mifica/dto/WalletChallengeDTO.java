package com.mifica.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public class WalletChallengeDTO {
    @NotBlank(message = "Endereço da carteira é obrigatório.")
    @Pattern(regexp = "^0x[a-fA-F0-9]{40}$", message = "Endereço de carteira inválido.")
    private String address;

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }
}