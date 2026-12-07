package br.com.zyven.implantacao.api;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import br.com.zyven.implantacao.infrastructure.ImplantacaoStore;
import br.com.zyven.implantacao.infrastructure.MatrizImplantacaoStore;
import br.com.zyven.implantacao.infrastructure.HistoricoImplantacaoStore;
import br.com.zyven.implantacao.domain.PlanoImplantacao;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/implantacoes")
public class ImplantacaoController {
    private final ImplantacaoStore store;
    private final MatrizImplantacaoStore matriz;
    private final HistoricoImplantacaoStore historico;

    public ImplantacaoController(ImplantacaoStore store, MatrizImplantacaoStore matriz, HistoricoImplantacaoStore historico) { this.store = store; this.matriz = matriz; this.historico = historico; }

    @GetMapping public List<ImplantacaoStore.Projeto> listar() { return store.listar(); }
    @GetMapping("/{id}") public ImplantacaoStore.Projeto obter(@PathVariable UUID id) { return store.obter(id); }
    @GetMapping("/pendencias") public List<ImplantacaoStore.Pendencia> pendencias() { return store.pendencias(); }
    @GetMapping("/agenda") public List<ImplantacaoStore.Compromisso> agenda() { return store.agenda(); }
    @GetMapping("/historico") public HistoricoImplantacaoStore.Contexto historico(@RequestParam LocalDate inicio, @RequestParam LocalDate fim,
            @RequestParam(required = false) UUID projetoId) { return historico.consultar(inicio, fim, projetoId); }

    @PostMapping public ImplantacaoStore.Projeto criar(@Valid @RequestBody ProjetoRequest request) {
        return store.criarProjeto(request.nome(), request.descricao());
    }

    @PostMapping("/planos") public ImplantacaoStore.Projeto criarPlano(@Valid @RequestBody PlanoRequest request) {
        return store.criarPlano(new PlanoImplantacao(request.nome(), request.descricao(), request.unidades(),
                request.etapas().stream().map(e -> new PlanoImplantacao.Etapa(e.nome(), e.peso(), e.porunidade(),
                        e.atividades().stream().map(a -> new PlanoImplantacao.Atividade(a.titulo(), a.descricao(), a.tipo(),
                                a.prioridade(), a.peso(), a.documentoobrigatorio(), a.exigencias())).toList())).toList()));
    }

    @PostMapping("/{id}/etapas") public ImplantacaoStore.Projeto etapa(@PathVariable UUID id, @Valid @RequestBody EtapaRequest request) {
        return store.criarEtapa(id, request.nome(), request.peso(), request.porunidade());
    }

    @PatchMapping("/{id}/etapas/{etapaId}") public ImplantacaoStore.Projeto atualizarEtapa(
            @PathVariable UUID id, @PathVariable UUID etapaId, @Valid @RequestBody AtualizarEtapaRequest request) {
        return store.atualizarEtapa(id, etapaId, request.nome(), request.peso());
    }

    @PostMapping("/{id}/unidades") public ImplantacaoStore.Projeto unidade(@PathVariable UUID id, @Valid @RequestBody UnidadeRequest request) {
        return store.criarUnidade(id, request.nome(), request.unidadepaiid());
    }

    @PostMapping("/{id}/exigencias") public ImplantacaoStore.Projeto criarExigencia(@PathVariable UUID id, @Valid @RequestBody ExigenciaRequest request) {
        return store.criarExigencia(id, request.nome());
    }

    @PatchMapping("/{id}/exigencias/{exigenciaId}") public ImplantacaoStore.Projeto renomearExigencia(
            @PathVariable UUID id, @PathVariable UUID exigenciaId, @Valid @RequestBody ExigenciaRequest request) {
        return store.renomearExigencia(id, exigenciaId, request.nome());
    }

    @PostMapping("/{id}/atividades/{atividadeId}/exigencias/{exigenciaId}") public ImplantacaoStore.Projeto vincularExigencia(
            @PathVariable UUID id, @PathVariable UUID atividadeId, @PathVariable UUID exigenciaId,
            @RequestParam(defaultValue = "false") boolean todasUnidades) {
        return store.vincularExigencia(id, atividadeId, exigenciaId, todasUnidades);
    }

    @DeleteMapping("/{id}/atividades/{atividadeId}/exigencias/{exigenciaId}") public ImplantacaoStore.Projeto desvincularExigencia(
            @PathVariable UUID id, @PathVariable UUID atividadeId, @PathVariable UUID exigenciaId) {
        return store.desvincularExigencia(id, atividadeId, exigenciaId);
    }

    @PostMapping("/{id}/etapas/{etapaId}/atividades") public ImplantacaoStore.Projeto atividade(
            @PathVariable UUID id, @PathVariable UUID etapaId, @Valid @RequestBody AtividadeRequest request) {
        return store.criarAtividade(id, etapaId, request.unidadeid(), request.titulo(), request.descricao(), request.tipo(),
                request.prioridade(), request.peso(), request.documentoobrigatorio(), request.dataplanejada(), request.datalimite());
    }

    @PostMapping("/{id}/etapas/{etapaId}/agendamentos") public ImplantacaoStore.Projeto agendarEtapa(
            @PathVariable UUID id, @PathVariable UUID etapaId, @Valid @RequestBody AgendamentoRequest request) {
        return store.agendarEtapa(id, etapaId, request.unidadeid(), request.titulo(), request.descricao(),
                request.tipo(), request.dataplanejada(), request.horaplanejada());
    }

    @PatchMapping("/{id}/atividades/{atividadeId}") public ImplantacaoStore.Projeto atualizar(
            @PathVariable UUID id, @PathVariable UUID atividadeId, @Valid @RequestBody AtualizarAtividadeRequest request) {
        return store.atualizarAtividade(id, atividadeId, request.estado(), request.descricao(), request.dataplanejada(), request.datalimite(), request.peso());
    }

    @PostMapping(value = "/{id}/atividades/{atividadeId}/documentos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImplantacaoStore.Documento anexar(@PathVariable UUID id, @PathVariable UUID atividadeId,
            @RequestParam MultipartFile arquivo, @RequestParam(required = false) UUID exigenciaid) throws IOException {
        DadosArquivo dados = prepararArquivo(arquivo);
        return store.anexar(id, atividadeId, dados.nome(), dados.tipo(), dados.conteudo(), exigenciaid);
    }

    @PostMapping(value = "/{id}/marcos/{marcoId}/documentos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public MatrizImplantacaoStore.Documento anexarMarco(@PathVariable UUID id, @PathVariable UUID marcoId,
            @RequestParam MultipartFile arquivo) throws IOException {
        DadosArquivo dados = prepararArquivo(arquivo);
        return matriz.anexarMarco(id, marcoId, dados.nome(), dados.tipo(), dados.conteudo());
    }

    private DadosArquivo prepararArquivo(MultipartFile arquivo) throws IOException {
        if (arquivo.isEmpty() || arquivo.getSize() > 10_000_000) throw new IllegalArgumentException("O arquivo deve ter entre 1 byte e 10 MB");
        String tipo = arquivo.getContentType();
        if (tipo == null || !List.of("application/pdf", "image/png", "image/jpeg", "image/webp", "image/heic", "image/heif", "text/plain",
                "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.oasis.opendocument.text").contains(tipo))
            throw new IllegalArgumentException("Use PDF, DOC, DOCX, ODT, foto ou texto simples");
        String nome = arquivo.getOriginalFilename() == null ? "documento" : arquivo.getOriginalFilename()
                .replaceAll("[\\r\\n\\\\/]", "_").trim();
        if (nome.isBlank()) nome = "documento";
        if (nome.length() > 255) nome = nome.substring(0, 255);
        return new DadosArquivo(nome, tipo, arquivo.getBytes());
    }

    private record DadosArquivo(String nome, String tipo, byte[] conteudo) { }

    @GetMapping("/documentos/{id}") public ResponseEntity<byte[]> documento(@PathVariable UUID id) {
        ImplantacaoStore.Arquivo arquivo = store.arquivo(id);
        boolean visualizavel = List.of("application/pdf", "image/png", "image/jpeg", "image/webp", "text/plain").contains(arquivo.tipo());
        String disposicao = (visualizavel ? "inline" : "attachment") + "; filename*=UTF-8''" + URLEncoder.encode(arquivo.nome(), StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, disposicao)
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType(arquivo.tipo())).body(arquivo.conteudo());
    }

    public record ProjetoRequest(@NotBlank @Size(max = 180) String nome, String descricao) { }
    public record PlanoRequest(@NotBlank @Size(max = 180) String nome, String descricao,
            @NotNull List<@NotBlank @Size(max = 180) String> unidades, @NotEmpty List<@Valid EtapaPlanoRequest> etapas) { }
    public record EtapaPlanoRequest(@NotBlank @Size(max = 180) String nome, @NotNull @DecimalMin("0.01") BigDecimal peso,
            boolean porunidade, @NotNull List<@Valid AtividadePlanoRequest> atividades) { }
    public record AtividadePlanoRequest(@NotBlank @Size(max = 180) String titulo, String descricao,
            @NotNull @Pattern(regexp = "VALIDACAO|TREINAMENTO|VISITA|DEMANDA|VIRADA|ACEITE|OUTRA") String tipo,
            @NotNull @Pattern(regexp = "BAIXA|MEDIA|ALTA|CRITICA") String prioridade,
            @NotNull @DecimalMin("0.01") BigDecimal peso, boolean documentoobrigatorio,
            List<@NotBlank @Size(max = 180) String> exigencias) { }
    public record EtapaRequest(@NotBlank @Size(max = 180) String nome, @NotNull @DecimalMin("0.00") BigDecimal peso, boolean porunidade) { }
    public record AtualizarEtapaRequest(@NotBlank @Size(max = 180) String nome, @NotNull @DecimalMin("0.00") BigDecimal peso) { }
    public record UnidadeRequest(@NotBlank @Size(max = 180) String nome, UUID unidadepaiid) { }
    public record ExigenciaRequest(@NotBlank @Size(max = 180) String nome) { }
    public record AtividadeRequest(UUID unidadeid, @NotBlank @Size(max = 180) String titulo, String descricao,
            @NotNull @Pattern(regexp = "VALIDACAO|TREINAMENTO|VISITA|DEMANDA|VIRADA|ACEITE|OUTRA") String tipo,
            @NotNull @Pattern(regexp = "BAIXA|MEDIA|ALTA|CRITICA") String prioridade,
            @NotNull @DecimalMin("0.01") BigDecimal peso, boolean documentoobrigatorio,
            LocalDate dataplanejada, LocalDate datalimite) { }
    public record AgendamentoRequest(@NotNull UUID unidadeid, @NotBlank @Size(max = 180) String titulo, String descricao,
            @NotNull @Pattern(regexp = "VISITA|TREINAMENTO|OUTRA") String tipo,
            @NotNull LocalDate dataplanejada, @NotNull java.time.LocalTime horaplanejada) { }
    public record AtualizarAtividadeRequest(@NotNull @Pattern(regexp = "PENDENTE|EM_ANDAMENTO|BLOQUEADA|CONCLUIDA") String estado,
            String descricao, LocalDate dataplanejada, LocalDate datalimite, @DecimalMin("0.01") BigDecimal peso) { }
}
