package com.mifica.controller;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import com.mifica.dto.EstatisticasDTO;
import com.mifica.dto.LoginDTO;
import com.mifica.dto.UsuarioCadastroDTO;
import com.mifica.dto.UsuarioDTO;
import com.mifica.dto.WalletChallengeDTO;
import com.mifica.dto.WalletLinkDTO;
import com.mifica.entity.Role;
import com.mifica.entity.Usuario;
import com.mifica.repository.UsuarioRepository;
import com.mifica.service.ReputacaoService;
import com.mifica.service.UsuarioService;
import com.mifica.util.JwtUtil;
import com.mifica.redis.GamificationPublisher;

/**
 * Controller principal de usuários — gerencia cadastro, login, perfil,
 * gamificação, reputação, conquistas e operações administrativas.
 *
 * Todos os endpoints começam com /api/usuarios.
 * Autenticação via JWT no header Authorization: Bearer {token}.
 */
@RestController
@RequestMapping("/api/usuarios")
public class UsuarioController {

    // ICP-TOTAL: 6
    // Controller de usuários com múltiplos endpoints e fluxos (cadastro, login, perfil, admin, gamificação).
    // ICP-01: Orquestra múltiplos fluxos (cadastro, login, perfil e administração) no mesmo controller.

    private static final String USUARIO_NAO_ENCONTRADO = "Usuário não encontrado.";
    private static final String TOKEN_INVALIDO = "Token inválido ou expirado.";

    @Autowired
    private UsuarioService usuarioService;

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private com.mifica.service.AuthService authService;

    @Autowired
    private ReputacaoService reputacaoService;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private BCryptPasswordEncoder passwordEncoder;

    @Value("${admin.cadastro.senha}")
    private String senhaCadastroAdmin;

    private final GamificationPublisher publisher;

    @Autowired
    public UsuarioController(GamificationPublisher publisher) {
        this.publisher = publisher;
    }

    @PostMapping("/validar-acesso-admin")
    public ResponseEntity<?> validarAcessoAdmin(@RequestBody Map<String, String> payload) {
        String senhaAcesso = payload.get("senhaAcesso");
        if (senhaAcesso == null || !senhaAcesso.trim().equals(senhaCadastroAdmin.trim())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Senha de acesso inválida.");
        }
        return ResponseEntity.ok("Acesso autorizado.");
    }

    // 🔧 Teste Swagger
    @GetMapping("/teste-swagger")
    public ResponseEntity<String> testarSwagger() {
        return ResponseEntity.ok("Swagger reconheceu o controller!");
    }

    // 🔧 Cadastro de usuário comum
    /**
     * Cadastro público de usuário.
     * Verifica duplicidade de email antes de criar a conta.
     * Senha é criptografada com BCrypt no UsuarioService.
     * 
     * Guardrail: @Valid ativa validação do DTO antes de processar.
     * Erro de validação é capturado por GlobalExceptionHandler.
     */
    @PostMapping("/cadastro")
    public ResponseEntity<?> cadastrarUsuario(@Valid @RequestBody UsuarioCadastroDTO dto) {
        // ICP-02: Cadastro possui bifurcação para reenvio de confirmação e tratamento de consistência transacional de e-mail.
        if (dto.getEmail() != null) {
            dto.setEmail(dto.getEmail().trim().toLowerCase());
        }

        if (usuarioService.emailJaExiste(dto.getEmail())) {
            return ResponseEntity.badRequest().body("Email já cadastrado.");
        }

        UsuarioDTO novo;
        try {
            UsuarioDTO dadosCadastro = new UsuarioDTO();
            dadosCadastro.setNome(dto.getNome());
            dadosCadastro.setEmail(dto.getEmail());
            dadosCadastro.setSenha(dto.getSenha());
            novo = usuarioService.criar(dadosCadastro);
        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.badRequest().body("Email já cadastrado.");
        }

        Map<String, Object> resposta = new HashMap<>();
        resposta.put("id", novo.getId());
        resposta.put("nome", novo.getNome());
        resposta.put("email", novo.getEmail());
        resposta.put("mensagem", "Cadastro realizado com sucesso!");
        return ResponseEntity.ok(resposta);
    }

    // 🔧 Cadastro de administrador
    /**
     * Cadastro de administrador (protegido por senha de acesso).
     * Cria usuário com role ADMIN e reputação inicial de 100.
     */
    @PostMapping("/cadastro-admin")
    public ResponseEntity<?> cadastrarAdmin(@RequestBody Map<String, Object> payload) {
        String senhaAcesso = (String) payload.get("senhaAcesso");
        if (senhaAcesso == null || !senhaAcesso.trim().equals(senhaCadastroAdmin.trim())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Senha de acesso inválida.");
        }

        Usuario novoAdmin = new Usuario();
        novoAdmin.setNome((String) payload.get("nome"));
        novoAdmin.setEmail((String) payload.get("email"));
        novoAdmin.setSenha(passwordEncoder.encode((String) payload.get("senha")));
        novoAdmin.setEnabled(Boolean.TRUE);
        novoAdmin.setRole(Role.ROLE_ADMIN);
        novoAdmin.setReputacao(100);
        novoAdmin.setConquistas(new ArrayList<>());
        novoAdmin.setTelefone((String) payload.get("telefone"));

        String dataStr = (String) payload.get("dataNascimento");
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        novoAdmin.setDataNascimento(LocalDate.parse(dataStr, formatter));

        usuarioRepository.save(novoAdmin);
        return ResponseEntity.ok("Administrador cadastrado com sucesso");
    }

 // 🔧 Login com JWT via POST (frontend/app)
    /**
     * Autenticação de usuário — valida credenciais e retorna token JWT.
     * O frontend armazena o token e envia no header Authorization.
     * 
     * Guardrail: @Valid ativa validação do DTO antes de processar.
     * Erro de validação é capturado por GlobalExceptionHandler.
     */
    @PostMapping("/login")
    public ResponseEntity<?> loginPost(@Valid @RequestBody LoginDTO dto) {
        // ICP-03: Login combina validação de credenciais, geração de JWT e montagem de payload para frontend.
        try {
            Map<String, Object> resposta = authService.authenticate(dto.getEmail(), dto.getSenha());
            return ResponseEntity.ok(resposta);
        } catch (RuntimeException e) {
            if (USUARIO_NAO_ENCONTRADO.equals(e.getMessage())) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(e.getMessage());
            }
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(e.getMessage());
        }
    }

    // 🔧 Listar todos (ADMIN)
    @GetMapping("/admin/usuarios")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<UsuarioDTO>> listarTodos() {
        return ResponseEntity.ok(usuarioService.listarTodos());
    }

    // 🔧 Buscar por email (ESPECÍFICO - vai antes de /{id})
    @GetMapping("/email/{email}")
    public ResponseEntity<?> buscarPorEmail(@PathVariable String email) {
        UsuarioDTO usuario = usuarioService.buscarPorEmailDTO(email);
        if (usuario == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(USUARIO_NAO_ENCONTRADO);
        }
        return ResponseEntity.ok(usuario);
    }

    // 🔧 Estatísticas (ESPECÍFICO - vai antes de /{id})
    @GetMapping("/estatisticas")
    public EstatisticasDTO getEstatisticas() {
        int totalUsuarios = usuarioService.contarUsuarios();
        double mediaReputacao = usuarioService.mediaReputacao();
        return new EstatisticasDTO(totalUsuarios, mediaReputacao);
    }

    // ========== ENDPOINTS /perfil/* (ESPECÍFICOS - VÃO ANTES DE /{id}) ==========

    // 🔧 Perfil do usuário autenticado
    /**
     * Retorna o perfil do usuário autenticado.
     * Extrai o email do token JWT e busca os dados no banco.
     */
    @GetMapping("/perfil")
    public ResponseEntity<?> perfil(@RequestHeader("Authorization") String token) {
        // ICP-04: Extração de identidade via JWT com tratamento explícito de token inválido e usuário inexistente.
        try {
            String email = jwtUtil.extrairEmail(token.replace("Bearer ", ""));
            Usuario usuario = usuarioService.buscarPorEmail(email);
            if (usuario == null) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(USUARIO_NAO_ENCONTRADO);
            }
            UsuarioDTO dto = usuarioService.converterParaDTO(usuario);
            return ResponseEntity.ok(dto);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(TOKEN_INVALIDO);
        }
    }

    @GetMapping("/perfil/carteira")
    public ResponseEntity<?> carteiraDoPerfil(@RequestHeader("Authorization") String token) {
        try {
            String email = jwtUtil.extrairEmail(token.replace("Bearer ", ""));
            Usuario usuario = usuarioService.buscarPorEmail(email);
            if (usuario == null) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(USUARIO_NAO_ENCONTRADO);
            }
            Map<String, Object> resposta = new HashMap<>();
            resposta.put("walletAddresses", usuarioService.listarCarteirasVinculadas(email));
            return ResponseEntity.ok(resposta);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(TOKEN_INVALIDO);
        }
    }

    @PostMapping("/perfil/carteira/desafio")
    public ResponseEntity<?> criarDesafioCarteira(@RequestHeader("Authorization") String token,
                                                   @Valid @RequestBody WalletChallengeDTO dto) {
        try {
            String email = jwtUtil.extrairEmail(token.replace("Bearer ", ""));
            String desafio = usuarioService.criarDesafioVinculoCarteira(email, dto.getAddress());
            return ResponseEntity.ok(Map.of("message", desafio));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(e.getMessage());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(TOKEN_INVALIDO);
        }
    }

    @PostMapping("/perfil/carteira")
    public ResponseEntity<?> vincularCarteira(@RequestHeader("Authorization") String token,
                                               @Valid @RequestBody WalletLinkDTO dto) {
        try {
            String email = jwtUtil.extrairEmail(token.replace("Bearer ", ""));
            String endereco = usuarioService.vincularCarteira(email, dto.getAddress(), dto.getSignature());
            return ResponseEntity.ok(Map.of("walletAddress", endereco));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(e.getMessage());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body("Esta carteira já está vinculada a outra conta.");
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(TOKEN_INVALIDO);
        }
    }

    // 🔧 Deletar conta
    @DeleteMapping("/perfil")
    public ResponseEntity<String> deletarConta(@RequestHeader("Authorization") String token) {
        try {
            String email = jwtUtil.extrairEmail(token.replace("Bearer ", ""));
            usuarioService.deletarPorEmail(email);
            return ResponseEntity.ok("Conta excluída com sucesso.");
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(TOKEN_INVALIDO);
        }
    }

    // 🔧 Atualizar reputação
    @PatchMapping("/perfil/reputacao")
    public ResponseEntity<String> atualizarReputacao(@RequestHeader("Authorization") String token,
                                                     @RequestBody int novaReputacao) {
        try {
            String email = jwtUtil.extrairEmail(token.replace("Bearer ", ""));
            boolean atualizado = reputacaoService.registrarAlteracao(email, novaReputacao);
            if (!atualizado) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(USUARIO_NAO_ENCONTRADO);
            }
            return ResponseEntity.ok("Reputação atualizada com sucesso.");
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(TOKEN_INVALIDO);
        }
    }

    // 🔧 Missão diária
    @GetMapping("/perfil/missao-diaria")
    public ResponseEntity<String> verificarMissaoDiaria(@RequestHeader("Authorization") String token) {
        try {
            String email = jwtUtil.extrairEmail(token.replace("Bearer ", ""));
            Usuario usuario = usuarioService.buscarPorEmail(email);
            if (usuario == null) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(USUARIO_NAO_ENCONTRADO);
            }
            boolean cumpriu = usuarioService.verificarMissaoDiaria(usuario);
            return ResponseEntity.ok(cumpriu
                ? "✅ Missão diária cumprida!"
                : "❌ Missão diária pendente.");
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(TOKEN_INVALIDO);
        }
    }

    // 🔧 Recompensas
    @PostMapping("/perfil/recompensas")
    public ResponseEntity<String> aplicarRecompensas(@RequestHeader("Authorization") String token) {
        try {
            String email = jwtUtil.extrairEmail(token.replace("Bearer ", ""));
            usuarioService.aplicarRecompensas(email);
            return ResponseEntity.ok("Recompensas aplicadas com sucesso.");
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(TOKEN_INVALIDO);
        }
    }

    // 🔧 Conquistas
    @GetMapping("/perfil/conquistas")
    public ResponseEntity<List<String>> listarConquistas(@RequestHeader("Authorization") String token) {
        try {
            String email = jwtUtil.extrairEmail(token.replace("Bearer ", ""));
            List<String> conquistas = usuarioService.listarConquistas(email);
            return ResponseEntity.ok(conquistas);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
    }

    // ========== ENDPOINTS /{id}/...* (ESPECÍFICOS COM SUBROTAS - VÃO ANTES DE /{id}) ==========

    // 🔧 Obter reputação por ID
    @GetMapping("/{id}/reputacao")
    public ResponseEntity<?> obterReputacao(@PathVariable Long id) {
        Optional<UsuarioDTO> usuario = usuarioService.buscarPorId(id);
        if (usuario.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(USUARIO_NAO_ENCONTRADO);
        }
        Map<String, Object> resposta = new HashMap<>();
        resposta.put("reputacao", usuario.get().getReputacao());
        return ResponseEntity.ok(resposta);
    }

    // 🔧 Atualizar senha por ID
    @PutMapping("/{id}/senha")
    public ResponseEntity<?> atualizarSenha(
            @PathVariable Long id,
            @RequestBody Map<String, String> payload,
            @RequestHeader("Authorization") String token) {
        // ICP-05: Alteração de senha depende de autorização por identidade do token e validações de domínio.
        try {
            String email = jwtUtil.extrairEmail(token.replace("Bearer ", ""));
            Usuario usuario = usuarioService.buscarPorEmail(email);

            if (usuario == null || !usuario.getId().equals(id)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Usuário não autorizado.");
            }

            String senhaAtual = payload.get("senhaAtual");
            String senhaNova = payload.get("senhaNova");

            usuarioService.atualizarSenha(id, senhaAtual, senhaNova);

            return ResponseEntity.ok("Senha atualizada com sucesso!");
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // 🔧 Adicionar pontos por ID
    @PostMapping("/{id}/points")
    public ResponseEntity<String> addPoints(@PathVariable Long id, @RequestParam int points) {
        // ICP-06: Publicação assíncrona desacopla request HTTP do processamento de pontuação.
        // Publica mensagem no canal Redis — processada assincronamente pelo subscriber
        publisher.publishEvent(id, points);
        return ResponseEntity.ok("📤 Evento de pontos enviado via Redis para usuário " + id);
    }

    // ========== ENDPOINTS GENÉRICOS /{id} (VÃO POR ÚLTIMO) ==========

    // 🔧 Buscar por ID
    @GetMapping("/{id:\\d+}")
    public ResponseEntity<?> buscarPorId(@PathVariable Long id) {
        Optional<UsuarioDTO> usuario = usuarioService.buscarPorId(id);
        return usuario.<ResponseEntity<?>>map(ResponseEntity::ok)
                      .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(USUARIO_NAO_ENCONTRADO));
    }

    // 🔧 Atualizar usuário
    @PutMapping("/{id:\\d+}")
    public ResponseEntity<UsuarioDTO> atualizarUsuario(@PathVariable Long id, @RequestBody UsuarioDTO dto) {
        UsuarioDTO atualizado = usuarioService.atualizarUsuario(id, dto);
        return ResponseEntity.ok(atualizado);
    }

    // 🔧 Deletar usuário por ID (admin)
    @DeleteMapping("/{id:\\d+}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<String> deletarUsuario(@PathVariable Long id) {
        try {
            Usuario usuario = usuarioService.buscarUsuarioPorId(id);
            usuarioService.excluir(usuario);
            return ResponseEntity.ok("Usuário excluído com sucesso.");
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(USUARIO_NAO_ENCONTRADO);
        }
    }

    // 🔧 HEAD para verificar existência
    @RequestMapping(value = "/{id:\\d+}", method = RequestMethod.HEAD)
    public ResponseEntity<Void> verificarExistencia(@PathVariable Long id) {
        boolean existe = usuarioService.existePorId(id);
        return existe ? ResponseEntity.ok().build() : ResponseEntity.notFound().build();
    }

    // 🔧 OPTIONS
    @RequestMapping(value = "", method = RequestMethod.OPTIONS)
    public ResponseEntity<Void> options() {
        HttpHeaders headers = new HttpHeaders();
        headers.add("Allow", "GET,POST,PUT,PATCH,DELETE,HEAD,OPTIONS");
        return new ResponseEntity<>(headers, HttpStatus.OK);
    }


}

