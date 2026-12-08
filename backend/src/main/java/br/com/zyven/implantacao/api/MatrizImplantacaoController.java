package br.com.zyven.implantacao.api;

import br.com.zyven.implantacao.infrastructure.MatrizImplantacaoStore;
import br.com.zyven.implantacao.infrastructure.ImplantacaoStore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/implantacoes/matriz")
public class MatrizImplantacaoController {
    private final MatrizImplantacaoStore store;
    private final ImplantacaoStore legado;
    public MatrizImplantacaoController(MatrizImplantacaoStore store, ImplantacaoStore legado) { this.store = store; this.legado = legado; }

    @GetMapping public List<MatrizImplantacaoStore.Projeto> listar() { return store.listar(); }
    @GetMapping("/{projetoId}") public MatrizImplantacaoStore.Projeto obter(@PathVariable UUID projetoId) { return store.obter(projetoId); }

    @PostMapping("/{projetoId}/modulos") public MatrizImplantacaoStore.Projeto modulo(@PathVariable UUID projetoId, @Valid @RequestBody NomeRequest request) {
        return store.criarModulo(projetoId, request.nome());
    }
    @PatchMapping("/{projetoId}/modulos/{moduloId}") public MatrizImplantacaoStore.Projeto renomearModulo(@PathVariable UUID projetoId, @PathVariable UUID moduloId, @Valid @RequestBody NomeRequest request) {
        return store.renomearModulo(projetoId, moduloId, request.nome());
    }
    @PostMapping("/{projetoId}/modulos/{moduloId}/etapas") public MatrizImplantacaoStore.Projeto etapa(@PathVariable UUID projetoId, @PathVariable UUID moduloId, @Valid @RequestBody NomeRequest request) {
        return store.criarEtapa(projetoId, moduloId, request.nome());
    }
    @DeleteMapping("/{projetoId}/etapas/{etapaId}") public MatrizImplantacaoStore.Projeto excluirEtapa(@PathVariable UUID projetoId, @PathVariable UUID etapaId) { return store.excluirEtapa(projetoId, etapaId); }
    @PatchMapping("/{projetoId}/etapas/{etapaId}") public MatrizImplantacaoStore.Projeto atualizarEtapa(@PathVariable UUID projetoId, @PathVariable UUID etapaId, @Valid @RequestBody EtapaRequest request) {
        return store.atualizarEtapa(projetoId, etapaId, request.nome(), request.peso());
    }
    @PatchMapping("/{projetoId}/etapas/{etapaId}/aplicacao") public MatrizImplantacaoStore.Projeto aplicacao(@PathVariable UUID projetoId, @PathVariable UUID etapaId, @RequestBody AplicacaoRequest request) {
        return store.configurarAplicacao(projetoId, etapaId, request.valetodasfrentes(), request.frentesaplicadas());
    }
    @PostMapping("/{projetoId}/unidades") public MatrizImplantacaoStore.Projeto unidade(@PathVariable UUID projetoId, @Valid @RequestBody NomeRequest request) {
        return store.criarUnidade(projetoId, request.nome());
    }
    @PatchMapping("/{projetoId}/unidades/{unidadeId}") public MatrizImplantacaoStore.Projeto renomearUnidade(@PathVariable UUID projetoId, @PathVariable UUID unidadeId, @Valid @RequestBody NomeRequest request) {
        return store.renomearUnidade(projetoId, unidadeId, request.nome());
    }
    @DeleteMapping("/{projetoId}/unidades/{unidadeId}") public MatrizImplantacaoStore.Projeto excluirUnidade(@PathVariable UUID projetoId, @PathVariable UUID unidadeId) {
        return store.excluirUnidade(projetoId, unidadeId);
    }
    @PostMapping("/{projetoId}/etapas/{etapaId}/marcos") public MatrizImplantacaoStore.Projeto marco(@PathVariable UUID projetoId, @PathVariable UUID etapaId, @Valid @RequestBody MarcoRequest request) {
        return store.criarMarco(projetoId, etapaId, request.unidadeid(), request.nome(), request.padrao());
    }
    @DeleteMapping("/{projetoId}/marcos/{marcoId}") public MatrizImplantacaoStore.Projeto excluirMarco(@PathVariable UUID projetoId, @PathVariable UUID marcoId) { return store.excluirMarco(projetoId, marcoId); }
    @PatchMapping("/{projetoId}/marcos/{marcoId}/padrao") public MatrizImplantacaoStore.Projeto padrao(@PathVariable UUID projetoId, @PathVariable UUID marcoId, @RequestBody PadraoRequest request) {
        return store.definirPadrao(projetoId, marcoId, request.padrao());
    }
    @PatchMapping("/{projetoId}/marcos/{marcoId}/conclusao") public MatrizImplantacaoStore.Projeto concluirMarco(@PathVariable UUID projetoId, @PathVariable UUID marcoId, @RequestBody ConclusaoRequest request) {
        return store.concluirMarco(projetoId, marcoId, request.concluido());
    }
    @PostMapping("/{projetoId}/etapas/{etapaId}/tarefas") public MatrizImplantacaoStore.Projeto tarefa(@PathVariable UUID projetoId, @PathVariable UUID etapaId, @Valid @RequestBody TarefaRequest request) {
        return store.criarTarefa(projetoId, etapaId, request.unidadeid(), request.marcoid(), request.titulo());
    }
    @PostMapping("/{projetoId}/etapas/{etapaId}/tarefas/todasfrentes") public MatrizImplantacaoStore.Projeto tarefaTodasFrentes(@PathVariable UUID projetoId, @PathVariable UUID etapaId, @Valid @RequestBody TarefaTodasFrentesRequest request) {
        return store.criarTarefaTodasFrentes(projetoId, etapaId, request.titulo());
    }
    @DeleteMapping("/{projetoId}/tarefas/{tarefaId}") public MatrizImplantacaoStore.Projeto excluirTarefa(@PathVariable UUID projetoId, @PathVariable UUID tarefaId) {
        return store.excluirTarefa(projetoId, tarefaId);
    }
    @PatchMapping("/{projetoId}/tarefas/{tarefaId}/impedimento") public MatrizImplantacaoStore.Projeto impedimento(@PathVariable UUID projetoId, @PathVariable UUID tarefaId, @RequestBody ImpedimentoRequest request) {
        return store.definirImpeditiva(projetoId, tarefaId, request.impeditiva());
    }
    @PatchMapping("/{projetoId}/tarefas/{tarefaId}") public MatrizImplantacaoStore.Projeto atualizarTarefa(
            @PathVariable UUID projetoId, @PathVariable UUID tarefaId, @Valid @RequestBody EstadoRequest request) {
        ImplantacaoStore.Atividade atividade = legado.obter(projetoId).etapas().stream().flatMap(e -> e.atividades().stream())
                .filter(a -> a.id().equals(tarefaId)).findFirst().orElseThrow(() -> new IllegalArgumentException("Tarefa não encontrada"));
        legado.atualizarAtividade(projetoId, tarefaId, request.estado(), atividade.descricao(), atividade.dataplanejada(), atividade.datalimite(), atividade.peso());
        return store.obter(projetoId);
    }
    @PatchMapping("/{projetoId}/etapas/{etapaId}/unidades/{unidadeId}") public MatrizImplantacaoStore.Projeto celula(@PathVariable UUID projetoId, @PathVariable UUID etapaId, @PathVariable UUID unidadeId, @Valid @RequestBody CelulaRequest request) {
        return store.atualizarCelula(projetoId, etapaId, unidadeId, request.datainicio(), request.prazo(), request.peso(), request.notas());
    }

    public record NomeRequest(@NotBlank @Size(max = 180) String nome) { }
    public record EtapaRequest(@NotBlank @Size(max = 180) String nome, @NotNull @DecimalMin("0.00") BigDecimal peso) { }
    public record AplicacaoRequest(boolean valetodasfrentes, List<UUID> frentesaplicadas) { }
    public record MarcoRequest(UUID unidadeid, @NotBlank @Size(max = 180) String nome, boolean padrao) { }
    public record PadraoRequest(boolean padrao) { }
    public record ConclusaoRequest(boolean concluido) { }
    public record TarefaRequest(UUID unidadeid, UUID marcoid, @NotBlank @Size(max = 180) String titulo) { }
    public record TarefaTodasFrentesRequest(@NotBlank @Size(max = 180) String titulo) { }
    public record EstadoRequest(@NotNull @Pattern(regexp = "PENDENTE|EM_ANDAMENTO|BLOQUEADA|CONCLUIDA") String estado) { }
    public record ImpedimentoRequest(boolean impeditiva) { }
    public record CelulaRequest(LocalDate datainicio, LocalDate prazo, @NotNull @DecimalMin("0.01") BigDecimal peso, String notas) { }
}
