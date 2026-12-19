package com.mifica.service;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.web3j.crypto.Keys;
import org.web3j.crypto.Sign;
import org.web3j.utils.Numeric;

import com.mifica.dto.UsuarioDTO;
import com.mifica.entity.Role;
import com.mifica.entity.SolicitacaoCredito;
import com.mifica.entity.Usuario;
import com.mifica.entity.UsuarioWallet;
import com.mifica.repository.UsuarioRepository;
import com.mifica.repository.UsuarioWalletRepository;

/**
 * Serviço principal de usuários — gerencia CRUD, autenticação,
 * reputação, conquistas, recompensas e alteração de senha.
 *
 * Senhas são criptografadas com BCrypt antes de persistir.
 * Todas as operações de banco são feitas via Spring Data JPA (UsuarioRepository).
 */
@Service
public class UsuarioService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int WALLET_CHALLENGE_TTL_MINUTES = 5;

    // ICP-TOTAL: 31
    // Serviço central com 31 pontos de decisão distribuídos entre cadastro, autenticação, perfil, reputação, conquistas e senha.
    // ICP-01: Serviço central concentra regras de autenticação, reputação, recompensas e manutenção de perfil.

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private UsuarioWalletRepository usuarioWalletRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    public boolean emailJaExiste(String email) {
        return usuarioRepository.findByEmail(email).isPresent();
    }

    // Cadastro com senha criptografada
    public UsuarioDTO criar(UsuarioDTO dto) {
        // ICP-02: Cadastro exige criptografia antes da persistência para manter invariantes de segurança.
        String senhaCriptografada = criptografarSenha(dto.getSenha());
        return criarUsuario(dto, senhaCriptografada);
    }

    private UsuarioDTO criarUsuario(UsuarioDTO dto, String senhaCriptografada) {
        Usuario usuario = new Usuario();
        usuario.setNome(dto.getNome());
        usuario.setEmail(dto.getEmail());
        usuario.setSenha(senhaCriptografada); // ✅ corrigido
        usuario.setEnabled(Boolean.TRUE);
        usuario.setReputacao(dto.getReputacao() != null ? dto.getReputacao() : 1);
        usuario.setNivel(dto.getNivel());
        usuario.setRole(formatarPapel(dto.getRole()));

        Usuario salvo = usuarioRepository.save(usuario);
        return converterParaDTO(salvo);
    }

    // ✅ Novo método para login
    /**
     * Valida credenciais de login.
     * Compara senha digitada com hash BCrypt armazenado no banco.
     */
    public boolean validarLogin(String email, String senhaDigitada) {
        // ICP-03: Autenticação combina múltiplas guard clauses (existência, ativação e senha).
        Usuario usuario = buscarPorEmail(email);
        if (usuario == null) throw new RuntimeException("Usuário não encontrado");
        if (!passwordEncoder.matches(senhaDigitada, usuario.getSenha())) {
            throw new RuntimeException("Senha inválida");
        }
        return true;
    }

    public boolean senhaCorreta(Usuario usuario, String senhaDigitada) {
        if (usuario == null || senhaDigitada == null) {
            return false;
        }

        String senhaArmazenada = usuario.getSenha();
        if (senhaArmazenada == null || senhaArmazenada.isBlank()) {
            return false;
        }

        try {
            return passwordEncoder.matches(senhaDigitada, senhaArmazenada);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private Role formatarPapel(String role) {
        // ICP-04: Normalização do papel aceita valor nulo ou em branco e cai no papel padrão.
        if (role == null || role.isBlank()) {
            return Role.ROLE_USER;
        }
        // ICP-05: Quando o papel já vem prefixado, a conversão evita duplicar o sufixo ROLE_.
        if (role.toUpperCase().startsWith("ROLE_")) {
            return Role.valueOf(role.toUpperCase());
        }
        return Role.valueOf("ROLE_" + role.toUpperCase());
    }

    public Optional<UsuarioDTO> buscarPorId(Long id) {
        return usuarioRepository.findById(Objects.requireNonNull(id)).map(this::converterParaDTO);
    }

    public Usuario buscarPorEmail(String email) {
        return usuarioRepository.findByEmail(email).orElse(null);
    }

    @Transactional
    public String criarDesafioVinculoCarteira(String email, String endereco) {
        String enderecoNormalizado = normalizarEnderecoCarteira(endereco);
        Usuario usuario = usuarioRepository.findByEmail(email)
            .orElseThrow(() -> new IllegalArgumentException("Usuário não encontrado."));

        if (usuarioWalletRepository.findByWalletAddressIgnoreCase(enderecoNormalizado).isPresent()) {
            UsuarioWallet wallet = usuarioWalletRepository.findByWalletAddressIgnoreCase(enderecoNormalizado).orElseThrow();
            if (wallet.getUsuario().getId().equals(usuario.getId())) {
                throw new IllegalStateException("Esta carteira já está vinculada à sua conta.");
            }
            throw new IllegalStateException("Esta carteira já está vinculada a outra conta.");
        }

        if (usuarioRepository.findByWalletAddressIgnoreCase(enderecoNormalizado).isPresent()) {
            throw new IllegalStateException("Esta carteira já está vinculada a outra conta.");
        }

        byte[] nonceBytes = new byte[24];
        SECURE_RANDOM.nextBytes(nonceBytes);
        String nonce = Numeric.toHexStringNoPrefix(nonceBytes);
        String challenge = String.join("\n",
            "Vincular carteira MetaMask à conta Mifica",
            "Conta: " + usuario.getEmail(),
            "Carteira: " + enderecoNormalizado,
            "Código de uso único: " + nonce,
            "Esta assinatura apenas comprova que você controla esta carteira. Não autoriza transação nem cobra gas."
        );

        usuario.setWalletLinkChallenge(challenge);
        usuario.setWalletLinkChallengeExpiresAt(LocalDateTime.now().plusMinutes(WALLET_CHALLENGE_TTL_MINUTES));
        usuarioRepository.save(usuario);
        return challenge;
    }

    @Transactional
    public String vincularCarteira(String email, String endereco, String assinatura) {
        String enderecoNormalizado = normalizarEnderecoCarteira(endereco);
        Usuario usuario = usuarioRepository.findByEmail(email)
            .orElseThrow(() -> new IllegalArgumentException("Usuário não encontrado."));

        String challenge = usuario.getWalletLinkChallenge();
        LocalDateTime expiracao = usuario.getWalletLinkChallengeExpiresAt();
        if (challenge == null || expiracao == null || expiracao.isBefore(LocalDateTime.now())) {
            limparDesafioCarteira(usuario);
            usuarioRepository.save(usuario);
            throw new IllegalArgumentException("A solicitação expirou. Inicie novamente a conexão da carteira.");
        }

        if (!challenge.contains("\nCarteira: " + enderecoNormalizado + "\n")) {
            throw new IllegalArgumentException("A carteira assinada não corresponde à solicitação.");
        }

        String enderecoRecuperado = recuperarEnderecoAssinante(challenge, assinatura);
        if (!enderecoNormalizado.equalsIgnoreCase(enderecoRecuperado)) {
            throw new IllegalArgumentException("A assinatura não corresponde à carteira informada.");
        }

        if (usuarioWalletRepository.findByWalletAddressIgnoreCase(enderecoNormalizado).isPresent()
                || usuarioRepository.findByWalletAddressIgnoreCase(enderecoNormalizado).isPresent()) {
            throw new IllegalStateException("Esta carteira já está vinculada a outra conta.");
        }

        usuarioWalletRepository.save(new UsuarioWallet(usuario, enderecoNormalizado));
        limparDesafioCarteira(usuario);
        usuarioRepository.save(usuario);
        return enderecoNormalizado;
    }

    @Transactional(readOnly = true)
    public List<String> listarCarteirasVinculadas(String email) {
        Usuario usuario = usuarioRepository.findByEmail(email)
            .orElseThrow(() -> new IllegalArgumentException("Usuário não encontrado."));

        List<String> enderecos = new ArrayList<>();
        for (UsuarioWallet wallet : usuarioWalletRepository.findAllByUsuarioIdOrderByCreatedAtAsc(usuario.getId())) {
            enderecos.add(wallet.getWalletAddress());
        }

        // Compatibilidade durante a transição de contas que ainda tenham apenas o campo legado.
        if (usuario.getWalletAddress() != null
                && enderecos.stream().noneMatch(endereco -> endereco.equalsIgnoreCase(usuario.getWalletAddress()))) {
            enderecos.add(0, usuario.getWalletAddress());
        }
        return enderecos;
    }

    private String recuperarEnderecoAssinante(String mensagem, String assinatura) {
        try {
            byte[] assinaturaBytes = Numeric.hexStringToByteArray(assinatura);
            if (assinaturaBytes.length != 65) {
                throw new IllegalArgumentException("Formato de assinatura inválido.");
            }

            byte v = assinaturaBytes[64];
            if (v < 27) {
                v += 27;
            }
            byte[] r = Arrays.copyOfRange(assinaturaBytes, 0, 32);
            byte[] s = Arrays.copyOfRange(assinaturaBytes, 32, 64);
            Sign.SignatureData signatureData = new Sign.SignatureData(v, r, s);
            var publicKey = Sign.signedPrefixedMessageToKey(mensagem.getBytes(StandardCharsets.UTF_8), signatureData);
            return "0x" + Keys.getAddress(publicKey);
        } catch (Exception exception) {
            throw new IllegalArgumentException("Não foi possível validar a assinatura da carteira.", exception);
        }
    }

    private String normalizarEnderecoCarteira(String endereco) {
        if (endereco == null || !endereco.matches("(?i)^0x[a-f0-9]{40}$")) {
            throw new IllegalArgumentException("Endereço de carteira inválido.");
        }
        return endereco.toLowerCase(java.util.Locale.ROOT);
    }

    private void limparDesafioCarteira(Usuario usuario) {
        usuario.setWalletLinkChallenge(null);
        usuario.setWalletLinkChallengeExpiresAt(null);
    }

    public UsuarioDTO buscarPorEmailDTO(String email) {
        Usuario usuario = buscarPorEmail(email);
        return usuario != null ? converterParaDTO(usuario) : null;
    }

    public void atualizarPerfil(String email, Usuario dadosAtualizados) {
        Usuario usuario = buscarPorEmail(email);
        // ICP-06: Atualização de perfil encerra cedo quando o usuário não existe.
        if (usuario == null) return;

        // ICP-07: Nome só é sobrescrito quando o payload traz um valor explícito.
        if (dadosAtualizados.getNome() != null) {
            usuario.setNome(dadosAtualizados.getNome());
        }
        // ICP-08: Senha só é recriptografada quando o payload realmente envia nova senha.
        if (dadosAtualizados.getSenha() != null) {
            usuario.setSenha(criptografarSenha(dadosAtualizados.getSenha()));
        }

        usuarioRepository.save(usuario);
    }

    public boolean atualizarReputacao(String email, int novaReputacao) {
        Usuario usuario = buscarPorEmail(email);
        // ICP-09: Atualização de reputação retorna falso quando o usuário não é encontrado.
        if (usuario == null) return false;

        aplicarRegrasDeReputacao(usuario, novaReputacao);
        usuarioRepository.save(Objects.requireNonNull(usuario));
        return true;
    }

    public void atualizarReputacao(Usuario usuario, int novaReputacao) {
        aplicarRegrasDeReputacao(usuario, novaReputacao);
        usuarioRepository.save(Objects.requireNonNull(usuario));
    }

    private void aplicarRegrasDeReputacao(Usuario usuario, int novaReputacao) {
        usuario.setReputacao(novaReputacao);
        usuario.setNivel(definirNivelPorReputacao(novaReputacao));
        aplicarRecompensas(usuario);
    }

    private String definirNivelPorReputacao(int reputacao) {
        if (reputacao >= 80) {
            return "AVANCADO";
        }
        if (reputacao >= 40) {
            return "INTERMEDIARIO";
        }
        return "INICIANTE";
    }

    public Usuario criarSolicitacao(BigDecimal valor, String descricao, LocalDate prazo, String email) {
        Usuario usuario = buscarPorEmail(email);

        SolicitacaoCredito nova = new SolicitacaoCredito();
        nova.setValorSolicitado(valor);
        nova.setDescricao(descricao);
        nova.setPrazoPagamento(prazo);
        nova.setStatus("PENDENTE");
        nova.setDataSolicitacao(LocalDateTime.now());

        usuario.adicionarSolicitacao(nova);
        return usuarioRepository.save(usuario);
    }

    public List<SolicitacaoCredito> listarSolicitacoes(String email) {
        Usuario usuario = buscarPorEmail(email);
        // ICP-10: Consulta de solicitações devolve lista vazia quando o usuário não existe.
        return usuario != null ? usuario.getSolicitacoes() : List.of();
    }

    public boolean verificarMissaoDiaria(Usuario usuario) {
        return usuario.cumpriuMissaoHoje();
    }

    public List<String> listarConquistas(String email) {
        Usuario usuario = buscarPorEmail(email);
        // ICP-11: Consulta de conquistas falha explicitamente quando o usuário não existe.
        if (usuario == null) throw new RuntimeException("Usuário não encontrado.");
        return usuario.getConquistas();
    }

    public void aplicarRecompensas(String email) {
        Usuario usuario = buscarPorEmail(email);
        // ICP-12: Aplicação de recompensas encerra sem efeito quando o usuário não existe.
        if (usuario == null) return;

        aplicarRecompensas(usuario);
        usuarioRepository.save(usuario);
    }

    private void aplicarRecompensas(Usuario usuario) {
        // ICP-13: Estrutura de conquistas é inicializada apenas quando ainda não existe.
        if (usuario.getConquistas() == null) {
            usuario.setConquistas(new ArrayList<>());
        }

        // ICP-14: Primeira solicitação só vira conquista quando há ao menos uma solicitação registrada.
        if (!usuario.getConquistas().contains("Primeira solicitação") && usuario.getSolicitacoes().size() >= 1) {
            usuario.getConquistas().add("Primeira solicitação");
        }

        // ICP-15: Reputação mínima de 5 desbloqueia a conquista correspondente sem duplicar itens.
        if (usuario.getReputacao() >= 5 && !usuario.getConquistas().contains("Reputação 5+")) {
            usuario.getConquistas().add("Reputação 5+");
        }
    }

    public void salvar(Usuario usuario) {
        usuarioRepository.save(Objects.requireNonNull(usuario));
    }

    public void excluir(Usuario usuario) {
        usuarioRepository.delete(Objects.requireNonNull(usuario));
    }

    public void deletarPorEmail(String email) {
        Usuario usuario = buscarPorEmail(email);
        // ICP-23: Exclusão por email falha explicitamente quando o usuário não existe.
        if (usuario == null) throw new RuntimeException("Usuário não encontrado para exclusão.");
        usuarioRepository.delete(usuario);
    }

    private String criptografarSenha(String senha) {
        return passwordEncoder.encode(senha);
    }

    // ✅ Agora é público para o controller usar
    public UsuarioDTO converterParaDTO(Usuario usuario) {
        UsuarioDTO dto = new UsuarioDTO(
            usuario.getId(),
            usuario.getNome(),
            usuario.getEmail(),
            null, // nunca expor senha no DTO
            usuario.getReputacao(),
            usuario.getNivel(),
            usuario.getDataNascimento(),
            usuario.getTelefone(),
            usuario.getRole() != null ? usuario.getRole().name() : null
        );
        dto.setWalletAddress(usuario.getWalletAddress());
        return dto;
    }

    public List<UsuarioDTO> listarTodos() {
        List<Usuario> usuarios = usuarioRepository.findAll();
        return usuarios.stream().map(this::converterParaDTO).toList();
    }

    public Optional<UsuarioDTO> atualizar(Long id, UsuarioDTO dto) {
        // ICP-24: Atualização parcial interrompe o fluxo quando o registro não existe.
        Optional<Usuario> optionalUsuario = usuarioRepository.findById(Objects.requireNonNull(id));
        if (optionalUsuario.isEmpty()) return Optional.empty();

        Usuario usuario = optionalUsuario.get();
        usuario.setNome(dto.getNome());
        usuario.setEmail(dto.getEmail());

        // ICP-25: Senha só é atualizada quando o payload traz conteúdo não vazio.
        if (dto.getSenha() != null && !dto.getSenha().isBlank()) {
            usuario.setSenha(criptografarSenha(dto.getSenha()));
        }

        // ICP-26: Reputação só é sobrescrita quando o payload informa novo valor.
        if (dto.getReputacao() != null) {
            usuario.setReputacao(dto.getReputacao());
        }

        // ICP-27: Papel só é convertido quando o payload envia role explícita.
        if (dto.getRole() != null) {
            usuario.setRole(formatarPapel(dto.getRole()));
        }

        usuarioRepository.save(usuario);
        return Optional.of(converterParaDTO(usuario));
    }

    public UsuarioDTO atualizarUsuario(Long id, UsuarioDTO dto) {
        Usuario usuario = usuarioRepository.findById(Objects.requireNonNull(id))
            .orElseThrow(() -> new RuntimeException("Usuário não encontrado."));

        usuario.setNome(dto.getNome());
        usuario.setEmail(dto.getEmail());

        // ICP-28: Nova senha só é aplicada quando veio preenchida e diferente de vazio.
        if (dto.getSenha() != null && !dto.getSenha().isBlank()) {
            usuario.setSenha(criptografarSenha(dto.getSenha()));
        }

        // ICP-28b: Reputação só é atualizada quando veio preenchida no DTO.
        if (dto.getReputacao() != null) {
            usuario.setReputacao(dto.getReputacao());
        }

        usuario.setNivel(dto.getNivel());

        // ICP-29: Role só é convertida quando o payload envia valor explícito.
        if (dto.getRole() != null) {
            usuario.setRole(formatarPapel(dto.getRole()));
        }

        Usuario atualizado = usuarioRepository.save(usuario);
        return converterParaDTO(atualizado);
    }

    public boolean existePorId(Long id) {
        return usuarioRepository.existsById(Objects.requireNonNull(id));
    }

    public Usuario buscarUsuarioPorId(Long id) {
        return usuarioRepository.findById(Objects.requireNonNull(id))
            .orElseThrow(() -> new RuntimeException("Usuário não encontrado."));
    }

    public int contarUsuarios() {
        return Math.toIntExact(usuarioRepository.count());
    }

    public double mediaReputacao() {
        List<Usuario> usuarios = usuarioRepository.findAll();
        if (usuarios.isEmpty()) return 0.0;
        double soma = usuarios.stream()
            .filter(Objects::nonNull)
            .mapToDouble(usuario -> usuario != null ? usuario.getReputacao() : 0)
            .sum();
        return soma / usuarios.size();
    }

    public void alterarPapel(Long id, Role novoPapel) {
        Usuario usuario = usuarioRepository.findById(Objects.requireNonNull(id))
            .orElseThrow(() -> new RuntimeException("Usuário não encontrado"));
        usuario.setRole(novoPapel);
        usuarioRepository.save(usuario);
    }

    public boolean atualizarSenha(Long id, String senhaAtual, String senhaNova) {
        Usuario usuario = usuarioRepository.findById(Objects.requireNonNull(id))
            .orElseThrow(() -> new RuntimeException("Usuário não encontrado."));

        if (!senhaCorreta(usuario, senhaAtual)) {
            throw new RuntimeException("Senha atual incorreta.");
        }

        usuario.setSenha(passwordEncoder.encode(senhaNova));
        usuarioRepository.save(usuario);
        return true;
    }
}