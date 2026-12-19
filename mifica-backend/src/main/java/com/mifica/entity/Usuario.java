package com.mifica.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.*;

@Entity
@Table(name = "usuarios", indexes = {
    @Index(name = "idx_usuario_role", columnList = "role"),
    @Index(name = "idx_usuario_enabled", columnList = "enabled"),
    @Index(name = "idx_usuario_reputacao", columnList = "reputacao")
})
public class Usuario {
    // ICP-TOTAL: 4
    // ICP-01: Entidade concentra estado de autenticação, perfil, reputação, conquistas e relacionamentos.
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String nome;

    @Column(unique = true, nullable = false)
    private String email;

    @Column(nullable = false, length = 255)
    private String senha;

    @Column(nullable = false)
    private Boolean enabled = Boolean.TRUE;

    private int reputacao = 50;

    @Column(length = 40)
    private String nivel;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Role role; // ✅ agora usa o enum externo

    private LocalDate dataNascimento;

    @Column(length = 30)
    private String telefone;

    @Column(name = "wallet_address", length = 42, unique = true)
    private String walletAddress;

    @Column(name = "wallet_link_challenge", length = 500)
    private String walletLinkChallenge;

    @Column(name = "wallet_link_challenge_expires_at")
    private LocalDateTime walletLinkChallengeExpiresAt;

    @OneToMany(mappedBy = "usuario", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<UsuarioWallet> wallets = new ArrayList<>();

    @OneToMany(mappedBy = "usuarioSolicitante", cascade = CascadeType.ALL)
    private List<SolicitacaoCredito> solicitacoes = new ArrayList<>();

    @OneToMany(mappedBy = "avaliado", cascade = CascadeType.ALL)
    private List<Avaliacao> avaliacoesRecebidas = new ArrayList<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "usuario_conquistas", joinColumns = @JoinColumn(name = "usuario_id"))
    @Column(name = "conquista")
    private List<String> conquistas = new ArrayList<>();

    public Usuario() {}

    public Usuario(Long id, String nome, String email, String senha, int reputacao, String nivel) {
        this.id = id;
        this.nome = nome;
        this.email = email;
        this.senha = senha;
        this.reputacao = reputacao;
        this.nivel = nivel;
    }

    // Getters e Setters
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getNome() {
        return nome;
    }

    public void setNome(String nome) {
        this.nome = nome;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getSenha() {
        return senha;
    }

    public void setSenha(String senha) {
        this.senha = senha;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public int getReputacao() {
        return reputacao;
    }

    public void setReputacao(int reputacao) {
        this.reputacao = reputacao;
    }

    public String getNivel() {
        return nivel;
    }

    public void setNivel(String novoNivel) {
        this.nivel = novoNivel;
    }

    public Role getRole() {
        return role;
    }

    public void setRole(Role role) {
        this.role = role;
    }

    public LocalDate getDataNascimento() {
        return dataNascimento;
    }

    public void setDataNascimento(LocalDate dataNascimento) {
        this.dataNascimento = dataNascimento;
    }

    public String getTelefone() {
        return telefone;
    }

    public void setTelefone(String telefone) {
        this.telefone = telefone;
    }

    public String getWalletAddress() {
        return walletAddress;
    }

    public void setWalletAddress(String walletAddress) {
        this.walletAddress = walletAddress;
    }

    public String getWalletLinkChallenge() {
        return walletLinkChallenge;
    }

    public void setWalletLinkChallenge(String walletLinkChallenge) {
        this.walletLinkChallenge = walletLinkChallenge;
    }

    public LocalDateTime getWalletLinkChallengeExpiresAt() {
        return walletLinkChallengeExpiresAt;
    }

    public void setWalletLinkChallengeExpiresAt(LocalDateTime walletLinkChallengeExpiresAt) {
        this.walletLinkChallengeExpiresAt = walletLinkChallengeExpiresAt;
    }

    public List<UsuarioWallet> getWallets() {
        return wallets;
    }

    public void adicionarWallet(UsuarioWallet wallet) {
        wallet.setUsuario(this);
        wallets.add(wallet);
    }

    public List<SolicitacaoCredito> getSolicitacoes() {
        return solicitacoes;
    }

    public void adicionarSolicitacao(SolicitacaoCredito solicitacao) {
        solicitacao.setUsuarioSolicitante(this);
        solicitacoes.add(solicitacao);
    }

    public List<Avaliacao> getAvaliacoesRecebidas() {
        return avaliacoesRecebidas;
    }

    public List<String> getConquistas() {
        return conquistas;
    }

    public void setConquistas(List<String> conquistas) {
        this.conquistas = conquistas;
    }

    public boolean cumpriuMissaoHoje() {
        // ICP-03: Missão diária depende de consulta temporal sobre coleção de solicitações.
        return solicitacoes.stream()
            .anyMatch(s -> s.getDataCriacao().toLocalDate().equals(LocalDate.now()));
    }

}
