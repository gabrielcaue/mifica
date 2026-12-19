package com.mifica.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mifica.entity.UsuarioWallet;

public interface UsuarioWalletRepository extends JpaRepository<UsuarioWallet, Long> {
    List<UsuarioWallet> findAllByUsuarioIdOrderByCreatedAtAsc(Long usuarioId);

    Optional<UsuarioWallet> findByWalletAddressIgnoreCase(String walletAddress);
}