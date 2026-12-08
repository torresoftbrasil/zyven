package br.com.zyven.implantacao;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import javax.sql.DataSource;

import br.com.zyven.implantacao.domain.PlanoImplantacao;
import br.com.zyven.implantacao.infrastructure.ImplantacaoStore;
import br.com.zyven.implantacao.infrastructure.HistoricoImplantacaoStore;
import br.com.zyven.implantacao.infrastructure.MatrizImplantacaoStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Transactional
class ImplantacaoStoreTest {
    @Autowired private ImplantacaoStore store;
    @Autowired private MatrizImplantacaoStore matriz;
    @Autowired private HistoricoImplantacaoStore historico;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private DataSource dataSource;

    @BeforeEach
    void prepararTabelasNaTransacao() {
        if (jdbc.queryForObject("select to_regclass('projetoimplantacao')", String.class) == null) {
            ScriptUtils.executeSqlScript(DataSourceUtils.getConnection(dataSource),
                    new ClassPathResource("db/migration/V14__criar_implantacoes.sql"));
        }
    }

    @Test
    void calculaPesosPorEtapaEUnidadeEExigeDocumentoParaAceite() {
        PlanoImplantacao plano = new PlanoImplantacao("Assistência Social", "Implantação", List.of("CRAS 1", "CRAS 2"), List.of(
                new PlanoImplantacao.Etapa("Importação", new BigDecimal("50"), false, List.of(
                        new PlanoImplantacao.Atividade("Validar pessoas", "", "VALIDACAO", "MEDIA", BigDecimal.ONE, false, List.of()))),
                new PlanoImplantacao.Etapa("Treinamento", new BigDecimal("50"), true, List.of(
                        new PlanoImplantacao.Atividade("Treinamento inicial", "", "TREINAMENTO", "ALTA", BigDecimal.ONE, true, List.of())))));
        var projeto = store.criarPlano(plano);
        assertEquals(0, projeto.progresso());
        assertEquals(2, projeto.etapas().get(1).atividades().size());

        var importacao = projeto.etapas().get(0).atividades().getFirst();
        projeto = store.atualizarAtividade(projeto.id(), importacao.id(), "CONCLUIDA", importacao.descricao(), null, null, null);
        assertEquals(50, projeto.progresso());

        var treino = projeto.etapas().get(1).atividades().getFirst();
        var idProjeto = projeto.id();
        assertThrows(IllegalArgumentException.class, () -> store.atualizarAtividade(idProjeto, treino.id(), "CONCLUIDA", "Feito", null, null, null));
        var anexo = store.anexar(idProjeto, treino.id(), "presenca.pdf", "application/pdf", new byte[]{1, 2});
        assertEquals("presenca.pdf", store.arquivo(anexo.id()).nome());
        assertArrayEquals(new byte[]{1, 2}, store.arquivo(anexo.id()).conteudo());
        assertEquals(0, jdbc.queryForObject("select count(*) from documentoimplantacao where id = ? and conteudo is not null", Integer.class, anexo.id()));
        projeto = store.atualizarAtividade(idProjeto, treino.id(), "CONCLUIDA", "Feito", null, null, null);
        assertEquals(75, projeto.progresso());
        assertTrue(store.pendencias().stream().anyMatch(item -> item.atividade().titulo().equals("Treinamento inicial")));
    }

    @Test
    void replicaModeloPorUnidadeSemMisturarModulos() {
        var projeto = store.criarProjeto("Prefeitura de Teste", "");
        var id = projeto.id();
        var original = matriz.obter(id).modulos().getFirst();
        matriz.renomearModulo(id, original.id(), "Assistência Social");
        matriz.criarModulo(id, "Cadastros");
        var etapa = matriz.criarEtapa(id, original.id(), "Validação").modulos().getFirst().etapas().getFirst();
        matriz.atualizarEtapa(id, etapa.id(), etapa.nome(), java.math.BigDecimal.valueOf(100));
        var modelo = matriz.criarMarco(id, etapa.id(), null, "Auditoria", true).modulos().getFirst().etapas().getFirst().modelos().getFirst();
        matriz.criarTarefa(id, etapa.id(), null, modelo.id(), "Validar arquivos");
        matriz.criarUnidade(id, "CRAS 1");
        var atual = matriz.obter(id);
        assertEquals(2, atual.modulos().size());
        assertTrue(atual.modulos().get(1).etapas().isEmpty());
        assertEquals(2, atual.modulos().getFirst().etapas().getFirst().celulas().size());
        assertTrue(atual.modulos().getFirst().etapas().getFirst().celulas().stream()
                .allMatch(c -> c.marcos().size() == 1 && c.marcos().getFirst().tarefas().size() == 1));
        var tarefas = atual.modulos().getFirst().etapas().getFirst().celulas().stream()
                .map(c -> c.marcos().getFirst().tarefas().getFirst()).toList();
        for (var tarefa : tarefas) {
            store.atualizarAtividade(id, tarefa.id(), "CONCLUIDA", null, null, null, null);
        }
        assertEquals(100, matriz.obter(id).modulos().getFirst().progresso());
        assertEquals(100, matriz.obter(id).progresso());
        var unidadeComProgresso = atual.unidades().get(1);
        assertThrows(IllegalArgumentException.class, () -> matriz.excluirUnidade(id, unidadeComProgresso.id()));
    }

    @Test
    void renomeiaEExcluiUnidadePendenteSemApagarSede() {
        var projeto = store.criarProjeto("Prefeitura de Teste", "");
        var id = projeto.id();
        var sede = matriz.obter(id).unidades().getFirst();
        var unidade = matriz.criarUnidade(id, "CRAS 1").unidades().get(1);
        assertThrows(IllegalArgumentException.class, () -> matriz.excluirUnidade(id, sede.id()));
        assertThrows(IllegalArgumentException.class, () -> matriz.renomearUnidade(id, unidade.id(), sede.nome()));
        matriz.renomearUnidade(id, unidade.id(), "CRAS Central");
        assertEquals("CRAS Central", matriz.obter(id).unidades().get(1).nome());
        var modulo = matriz.obter(id).modulos().getFirst();
        var etapa = matriz.criarEtapa(id, modulo.id(), "Validação").modulos().getFirst().etapas().getFirst();
        var modelo = matriz.criarMarco(id, etapa.id(), null, "Auditoria", true).modulos().getFirst().etapas().getFirst().modelos().getFirst();
        matriz.criarTarefa(id, etapa.id(), null, modelo.id(), "Validar dados");
        assertEquals(1, matriz.obter(id).modulos().getFirst().etapas().getFirst().celulas().get(1).marcos().size());
        matriz.excluirUnidade(id, unidade.id());
        assertEquals(List.of(sede.id()), matriz.obter(id).unidades().stream().map(MatrizImplantacaoStore.Unidade::id).toList());
    }

    @Test
    void anexaDocumentoNaSubetapaDaUnidadeEProtegeSeusDados() {
        var projeto = store.criarProjeto("Prefeitura de Teste", "");
        var id = projeto.id();
        var modulo = matriz.obter(id).modulos().getFirst();
        var etapa = matriz.criarEtapa(id, modulo.id(), "Validação").modulos().getFirst().etapas().getFirst();
        var unidade = matriz.criarUnidade(id, "CRAS 1").unidades().get(1);
        var marco = matriz.criarMarco(id, etapa.id(), unidade.id(), "Auditoria", false)
                .modulos().getFirst().etapas().getFirst().celulas().get(1).marcos().getFirst();
        var documento = matriz.anexarMarco(id, marco.id(), "auditoria.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document", new byte[]{1, 2, 3});
        assertEquals("auditoria.docx", store.arquivo(documento.id()).nome());
        assertEquals(documento.id(), matriz.obter(id).modulos().getFirst().etapas().getFirst()
                .celulas().get(1).marcos().getFirst().documentos().getFirst().id());
        assertThrows(IllegalArgumentException.class, () -> matriz.excluirUnidade(id, unidade.id()));
        var outroProjeto = store.criarProjeto("Outro cliente", "");
        assertThrows(IllegalArgumentException.class, () -> matriz.anexarMarco(outroProjeto.id(), marco.id(), "outro.pdf", "application/pdf", new byte[]{1}));
    }

    @Test
    void etapaSeletivaBloqueiaFrenteForaDoEscopoECalculaImpactoSemEla() {
        var projeto = store.criarProjeto("Escopo seletivo", "");
        var id = projeto.id();
        var modulo = matriz.obter(id).modulos().getFirst();
        var etapa = matriz.criarEtapa(id, modulo.id(), "Importação").modulos().getFirst().etapas().getFirst();
        matriz.atualizarEtapa(id, etapa.id(), etapa.nome(), BigDecimal.valueOf(100));
        var iptu = matriz.criarUnidade(id, "IPTU").unidades().get(1);
        var tributacao = matriz.criarUnidade(id, "Tributação").unidades().get(2);
        matriz.configurarAplicacao(id, etapa.id(), false, List.of(iptu.id()));
        var atual = matriz.obter(id).modulos().getFirst().etapas().getFirst();
        assertEquals("NAO_APLICA", atual.celulas().getFirst().estado());
        assertEquals("NAO_APLICA", atual.celulas().get(2).estado());
        assertEquals(tributacao.id(), atual.celulas().get(2).unidadeid());
        assertThrows(IllegalArgumentException.class, () -> matriz.criarTarefa(id, etapa.id(), tributacao.id(), null, "Fora do escopo"));
        assertThrows(IllegalArgumentException.class, () -> store.agendarEtapa(id, etapa.id(), tributacao.id(), "Visita indevida", null, "VISITA", LocalDate.now(), LocalTime.NOON));
        store.agendarEtapa(id, etapa.id(), iptu.id(), "Reunião IPTU", null, "VISITA", LocalDate.now().plusDays(1), LocalTime.NOON);
        assertTrue(store.agenda().stream().anyMatch(item -> item.atividade().titulo().equals("Reunião IPTU")));
        assertEquals(0, matriz.obter(id).modulos().getFirst().etapas().getFirst().celulas().get(1).total());
        var tarefa = matriz.criarTarefa(id, etapa.id(), iptu.id(), null, "Validar IPTU")
                .modulos().getFirst().etapas().getFirst().celulas().get(1).tarefas().stream()
                .filter(item -> item.titulo().equals("Validar IPTU")).findFirst().orElseThrow();
        matriz.definirImpeditiva(id, tarefa.id(), true);
        assertEquals("BLOQUEADA", matriz.obter(id).modulos().getFirst().etapas().getFirst().celulas().get(1).estado());
        store.atualizarAtividade(id, tarefa.id(), "CONCLUIDA", null, null, null, null);
        assertEquals(100, matriz.obter(id).progresso());
        assertEquals("CONCLUIDA", matriz.obter(id).modulos().getFirst().etapas().getFirst().celulas().get(1).estado());
        assertThrows(IllegalArgumentException.class, () -> matriz.configurarAplicacao(id, etapa.id(), false, List.of(tributacao.id())));
    }

    @Test
    void criaDemandaEmTodasAsFrentesAplicaveisComCopiasIndependentes() {
        var id = store.criarProjeto("Demandas por frente", "").id();
        var modulo = matriz.obter(id).modulos().getFirst();
        var etapa = matriz.criarEtapa(id, modulo.id(), "Validação").modulos().getFirst().etapas().getFirst();
        var iptu = matriz.criarUnidade(id, "IPTU").unidades().get(1);
        var iss = matriz.criarUnidade(id, "ISS").unidades().get(2);
        var foraDoEscopo = matriz.criarUnidade(id, "Protocolo").unidades().get(3);
        matriz.configurarAplicacao(id, etapa.id(), false, List.of(iptu.id(), iss.id()));

        var atualizado = matriz.criarTarefaTodasFrentes(id, etapa.id(), "Conferir migração")
                .modulos().getFirst().etapas().getFirst();
        assertEquals(0, atualizado.celulas().getFirst().tarefas().size());
        assertEquals(1, atualizado.celulas().get(1).tarefas().size());
        assertEquals(1, atualizado.celulas().get(2).tarefas().size());
        assertEquals(0, atualizado.celulas().get(3).tarefas().size());
        assertEquals("NAO_APLICA", atualizado.celulas().get(3).estado());
        assertTrue(!atualizado.celulas().get(1).tarefas().getFirst().id()
                .equals(atualizado.celulas().get(2).tarefas().getFirst().id()));
        assertEquals(foraDoEscopo.id(), atualizado.celulas().get(3).unidadeid());
    }

    @Test
    void historicoIncluiNotasEventosETextoDeEvidencias() {
        var projeto = store.criarProjeto("Histórico", "");
        var id = projeto.id();
        var modulo = matriz.obter(id).modulos().getFirst();
        var etapa = matriz.criarEtapa(id, modulo.id(), "Validação").modulos().getFirst().etapas().getFirst();
        var frente = matriz.obter(id).unidades().getFirst();
        matriz.atualizarCelula(id, etapa.id(), frente.id(), LocalDate.now(), LocalDate.now().plusDays(3), BigDecimal.ONE, "Dados conferidos");
        var marco = matriz.criarMarco(id, etapa.id(), frente.id(), "Documentação", false)
                .modulos().getFirst().etapas().getFirst().celulas().getFirst().marcos().getFirst();
        matriz.anexarMarco(id, marco.id(), "resumo.txt", "text/plain", "Evidência da semana".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var contexto = historico.consultar(LocalDate.now().minusDays(1), LocalDate.now(), id);
        assertTrue(contexto.eventos().stream().anyMatch(e -> e.dados().contains("Dados conferidos")));
        assertTrue(contexto.evidencias().stream().anyMatch(e -> e.texto().contains("Evidência da semana")));
        assertEquals("EM_ANDAMENTO", contexto.estadoAtual().getFirst().modulos().getFirst().etapas().getFirst().celulas().getFirst().estado());
    }
}
