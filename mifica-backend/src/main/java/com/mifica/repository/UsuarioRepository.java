package com.mifica.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mifica.entity.Usuario;

import java.util.Optional;

// ICP-TOTAL: 0
// Interface de repositório Spring Data: apenas expõe consultas de usuário.
public interface UsuarioRepository extends JpaRepository<Usuario, Long> {
    Optional<Usuario> findByEmail(String email);

    Optional<Usuario> findByWalletAddressIgnoreCase(String walletAddress);
}
