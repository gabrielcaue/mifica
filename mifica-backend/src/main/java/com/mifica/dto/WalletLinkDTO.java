package com.mifica.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class WalletLinkDTO {
    @NotBlank(message = "Endereço da carteira é obrigatório.")
    @Pattern(regexp = "^0x[a-fA-F0-9]{40}$", message = "Endereço de carteira inválido.")
    private String address;

    @NotBlank(message = "Assinatura da carteira é obrigatória.")
    @Size(max = 132)
    private String signature;

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public String getSignature() {
        return signature;
    }

    public void setSignature(String signature) {
        this.signature = signature;
    }
}