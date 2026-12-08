package br.com.zyven.implantacao.infrastructure;

import br.com.zyven.implantacao.domain.ProgressoImplantacao;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class MatrizImplantacaoStore {
    private final JdbcTemplate jdbc;
    private final ArquivoImplantacaoStore arquivos;

    public MatrizImplantacaoStore(JdbcTemplate jdbc, ArquivoImplantacaoStore arquivos) { this.jdbc = jdbc; this.arquivos = arquivos; }

    public record Projeto(UUID id, String nome, int progresso, List<Unidade> unidades, List<Modulo> modulos) { }
    public record Unidade(UUID id, String nome, int ordem) { }
    public record Modulo(UUID id, String nome, int progresso, List<Etapa> etapas) { }
    public record Etapa(UUID id, String nome, BigDecimal peso, int progresso, boolean valetodasfrentes,
                        List<UUID> frentesaplicadas, List<Marco> modelos, List<Celula> celulas) { }
    public record Celula(UUID unidadeid, String estado, LocalDate datainicio, LocalDate prazo, BigDecimal peso, String notas,
                         int progresso, int concluidas, int total, List<Marco> marcos, List<Tarefa> tarefas) { }
    public record Marco(UUID id, String nome, boolean padrao, boolean concluido, int concluidas, int total, List<Tarefa> tarefas, List<Documento> documentos) { }
    public record Documento(UUID id, String nome, String tipo) { }
    public record Tarefa(UUID id, String titulo, String estado, String descricao, LocalDate dataplanejada,
                         LocalTime horaplanejada, LocalDate datalimite, boolean impeditiva, List<Documento> documentos) { }

    @Transactional(readOnly = true)
    public List<Projeto> listar() {
        return jdbc.query("select id, nome from projetoimplantacao order by datacadastro desc", (rs, row) -> montarProjeto(rs));
    }

    @Transactional(readOnly = true)
    public Projeto obter(UUID projetoId) {
        return jdbc.query("select id, nome from projetoimplantacao where id = ?", rs -> {
            if (!rs.next()) throw new IllegalArgumentException("Projeto não encontrado");
            return montarProjeto(rs);
        }, projetoId);
    }

    private Projeto montarProjeto(ResultSet rs) throws SQLException {
        UUID id = rs.getObject("id", UUID.class);
        List<Unidade> unidades = jdbc.query("select id, nome, ordem from unidadeimplantacao where projetoid = ? order by ordem, nome",
                (r, n) -> new Unidade(r.getObject("id", UUID.class), r.getString("nome"), r.getInt("ordem")), id);
        List<Modulo> modulos = jdbc.query("select id, nome from moduloimplantacao where projetoid = ? order by ordem, nome",
                (r, n) -> montarModulo(r, unidades), id);
        BigDecimal concluido = modulos.stream().flatMap(m -> m.etapas().stream())
                .map(e -> e.peso().multiply(BigDecimal.valueOf(e.progresso())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        int progresso = Math.min(100, concluido.divide(BigDecimal.valueOf(100), 0, java.math.RoundingMode.HALF_UP).intValue());
        return new Projeto(id, rs.getString("nome"), progresso, unidades, modulos);
    }

    private Modulo montarModulo(ResultSet rs, List<Unidade> unidades) throws SQLException {
        UUID id = rs.getObject("id", UUID.class);
        List<Etapa> etapas = jdbc.query("select id, nome, peso, valetodasfrentes from etapaimplantacao where moduloid = ? order by ordem, nome",
                (r, n) -> montarEtapa(r, unidades), id);
        int progresso = percentual(etapas.stream().map(e -> new ProgressoImplantacao.Parcela(e.peso(), e.progresso())).toList());
        return new Modulo(id, rs.getString("nome"), progresso, etapas);
    }

    private Etapa montarEtapa(ResultSet rs, List<Unidade> unidades) throws SQLException {
        UUID id = rs.getObject("id", UUID.class);
        boolean todas = rs.getBoolean("valetodasfrentes");
        List<UUID> aplicadas = todas ? unidades.stream().map(Unidade::id).toList() : jdbc.query(
                "select unidadeid from aplicacaoetapafrente where etapaid = ?", (r, n) -> r.getObject("unidadeid", UUID.class), id);
        List<Marco> modelos = jdbc.query("select id, nome, padrao, concluido from marcoimplantacao where etapaid = ? and unidadeid is null order by ordem, nome",
                (r, n) -> montarMarco(r), id);
        List<Celula> celulas = unidades.stream().map(unidade -> aplicadas.contains(unidade.id()) ? montarCelula(id, unidade.id())
                : new Celula(unidade.id(), "NAO_APLICA", null, null, BigDecimal.ONE, null, 0, 0, 0, List.of(), List.of())).toList();
        int progresso = percentual(celulas.stream().filter(c -> !c.estado().equals("NAO_APLICA"))
                .map(c -> new ProgressoImplantacao.Parcela(c.peso(), c.progresso())).toList());
        return new Etapa(id, rs.getString("nome"), rs.getBigDecimal("peso"), progresso, todas, aplicadas, modelos, celulas);
    }

    private Celula montarCelula(UUID etapaId, UUID unidadeId) {
        List<Marco> marcos = jdbc.query("select id, nome, padrao, concluido from marcoimplantacao where etapaid = ? and unidadeid = ? order by ordem, nome",
                (r, n) -> montarMarco(r), etapaId, unidadeId);
        List<Tarefa> soltas = tarefas(etapaId, unidadeId, null);
        int total = marcos.size() + (int) soltas.stream().filter(t -> t.horaplanejada() == null).count();
        int concluidas = (int) marcos.stream().filter(Marco::concluido).count()
                + (int) soltas.stream().filter(t -> t.horaplanejada() == null && t.estado().equals("CONCLUIDA")).count();
        int progresso = total == 0 ? 0 : Math.round(100f * concluidas / total);
        List<Celula> propriedades = jdbc.query("select estado, datainicio, prazo, peso, notas from celulaimplantacao where etapaid = ? and unidadeid = ?",
                (r, n) -> new Celula(unidadeId, r.getString("estado"), data(r, "datainicio"), data(r, "prazo"), r.getBigDecimal("peso"),
                        r.getString("notas"), progresso, concluidas, total, marcos, soltas), etapaId, unidadeId);
        boolean bloqueada = java.util.stream.Stream.concat(marcos.stream().flatMap(m -> m.tarefas().stream()), soltas.stream())
                .anyMatch(t -> t.impeditiva() && !t.estado().equals("CONCLUIDA"));
        if (!propriedades.isEmpty()) {
            Celula salva = propriedades.getFirst();
            String estado = estadoCalculado(bloqueada, total, concluidas, salva.datainicio());
            return new Celula(unidadeId, estado, salva.datainicio(), salva.prazo(), salva.peso(), salva.notas(), progresso, concluidas, total, marcos, soltas);
        }
        return new Celula(unidadeId, estadoCalculado(bloqueada, total, concluidas, null), null, null, BigDecimal.ONE, null, progresso, concluidas, total, marcos, soltas);
    }

    private String estadoCalculado(boolean bloqueada, int total, int concluidas, LocalDate inicio) {
        if (bloqueada) return "BLOQUEADA";
        if (total > 0 && concluidas == total) return "CONCLUIDA";
        if (concluidas > 0 || inicio != null && !inicio.isAfter(LocalDate.now())) return "EM_ANDAMENTO";
        return "PENDENTE";
    }

    private Marco montarMarco(ResultSet rs) throws SQLException {
        UUID id = rs.getObject("id", UUID.class);
        List<Tarefa> tarefas = jdbc.query("select id, titulo from tarefamodeloimplantacao where marcoid = ? order by ordem",
                (r, n) -> new Tarefa(r.getObject("id", UUID.class), r.getString("titulo"), "MODELO", null, null, null, null, false, List.of()), id);
        if (!tarefas.isEmpty()) return new Marco(id, rs.getString("nome"), rs.getBoolean("padrao"), false, 0, tarefas.size(), tarefas, List.of());
        List<Tarefa> atividades = jdbc.query("select a.id, a.titulo, a.estado, a.descricao, a.dataplanejada, a.horaplanejada, a.datalimite, a.impeditiva from atividadeimplantacao a where a.marcoid = ? order by a.ordem, a.datacadastro",
                (r, n) -> new Tarefa(r.getObject("id", UUID.class), r.getString("titulo"), r.getString("estado"),
                        r.getString("descricao"), data(r, "dataplanejada"), r.getObject("horaplanejada", LocalTime.class), data(r, "datalimite"), r.getBoolean("impeditiva"), documentos("atividadeid", r.getObject("id", UUID.class))), id);
        int concluidas = (int) atividades.stream().filter(t -> t.estado().equals("CONCLUIDA")).count();
        boolean concluido = atividades.isEmpty() ? rs.getBoolean("concluido") : concluidas == atividades.size();
        return new Marco(id, rs.getString("nome"), rs.getBoolean("padrao"), concluido, concluidas, atividades.size(), atividades,
                documentos("marcoid", id));
    }

    private List<Tarefa> tarefas(UUID etapaId, UUID unidadeId, UUID marcoId) {
        return jdbc.query("select a.id, a.titulo, a.estado, a.descricao, a.dataplanejada, a.horaplanejada, a.datalimite, a.impeditiva from atividadeimplantacao a where a.etapaid = ? and (a.unidadeid = ? or (a.unidadeid is null and exists (select 1 from unidadeimplantacao u where u.id = ? and u.ordem = 0))) and a.marcoid is not distinct from ? order by a.ordem, a.datacadastro",
                (r, n) -> new Tarefa(r.getObject("id", UUID.class), r.getString("titulo"), r.getString("estado"),
                        r.getString("descricao"), data(r, "dataplanejada"), r.getObject("horaplanejada", LocalTime.class), data(r, "datalimite"), r.getBoolean("impeditiva"), documentos("atividadeid", r.getObject("id", UUID.class))), etapaId, unidadeId, unidadeId, marcoId);
    }

    private List<Documento> documentos(String campo, UUID destinoId) {
        return jdbc.query("select id, nome, tipo from documentoimplantacao where " + campo + " = ? order by datacadastro",
                (r, n) -> new Documento(r.getObject("id", UUID.class), r.getString("nome"), r.getString("tipo")), destinoId);
    }

    private LocalDate data(ResultSet rs, String campo) throws SQLException {
        java.sql.Date valor = rs.getDate(campo);
        return valor == null ? null : valor.toLocalDate();
    }

    private int percentual(List<ProgressoImplantacao.Parcela> parcelas) { return ProgressoImplantacao.percentual(parcelas); }

    @Transactional
    public Documento anexarMarco(UUID projetoId, UUID marcoId, String nome, String tipo, byte[] conteudo) {
        Integer existe = jdbc.queryForObject("select count(*) from marcoimplantacao m join etapaimplantacao e on e.id = m.etapaid join unidadeimplantacao u on u.id = m.unidadeid where m.id = ? and e.projetoid = ? and u.projetoid = ?", Integer.class,
                marcoId, projetoId, projetoId);
        if (existe == null || existe == 0) throw new IllegalArgumentException("Subetapa da frente não encontrada neste projeto");
        UUID id = UUID.randomUUID();
        var gravado = arquivos.gravar(id, conteudo);
        jdbc.update("insert into documentoimplantacao (id, marcoid, nome, tipo, tamanho, chavearquivo, sha256) values (?, ?, ?, ?, ?, ?, ?)",
                id, marcoId, nome, tipo, conteudo.length, gravado.chave(), gravado.sha256());
        return new Documento(id, nome, tipo);
    }

    @Transactional
    public Projeto criarModulo(UUID projetoId, String nome) {
        obter(projetoId);
        jdbc.update("insert into moduloimplantacao (id, projetoid, nome, ordem) values (?, ?, ?, (select count(*) from moduloimplantacao where projetoid = ?))",
                UUID.randomUUID(), projetoId, nome.trim(), projetoId);
        return obter(projetoId);
    }

    @Transactional
    public Projeto renomearModulo(UUID projetoId, UUID moduloId, String nome) {
        exigirModulo(projetoId, moduloId);
        jdbc.update("update moduloimplantacao set nome = ? where id = ?", nome.trim(), moduloId);
        return obter(projetoId);
    }

    @Transactional
    public Projeto criarEtapa(UUID projetoId, UUID moduloId, String nome) {
        exigirModulo(projetoId, moduloId);
        jdbc.update("insert into etapaimplantacao (id, projetoid, moduloid, nome, peso, porunidade, ordem) values (?, ?, ?, ?, 0, true, (select count(*) from etapaimplantacao where moduloid = ?))",
                UUID.randomUUID(), projetoId, moduloId, nome.trim(), moduloId);
        return obter(projetoId);
    }

    @Transactional
    public Projeto excluirEtapa(UUID projetoId, UUID etapaId) {
        exigirEtapa(projetoId, etapaId);
        Integer trabalho = jdbc.queryForObject("select count(*) from atividadeimplantacao a where a.etapaid = ? and (a.estado <> 'PENDENTE' or exists (select 1 from documentoimplantacao d where d.atividadeid = a.id))", Integer.class, etapaId);
        Integer marcos = jdbc.queryForObject("select count(*) from marcoimplantacao where etapaid = ? and concluido = true", Integer.class, etapaId);
        Integer documentos = jdbc.queryForObject("select count(*) from documentoimplantacao d join marcoimplantacao m on m.id = d.marcoid where m.etapaid = ?", Integer.class, etapaId);
        Integer celulas = jdbc.queryForObject("select count(*) from celulaimplantacao where etapaid = ? and (datainicio is not null or prazo is not null or nullif(btrim(notas), '') is not null)", Integer.class, etapaId);
        if (trabalho > 0 || marcos > 0 || documentos > 0 || celulas > 0) throw new IllegalArgumentException("Esta etapa já tem progresso, datas, notas ou evidências e não pode ser excluída");
        jdbc.update("delete from etapaimplantacao where id = ?", etapaId);
        return obter(projetoId);
    }

    @Transactional
    public Projeto excluirMarco(UUID projetoId, UUID marcoId) {
        etapaDoMarco(projetoId, marcoId);
        Integer trabalho = jdbc.queryForObject("select count(*) from atividadeimplantacao a where a.marcoid = ? and (a.estado <> 'PENDENTE' or exists (select 1 from documentoimplantacao d where d.atividadeid = a.id))", Integer.class, marcoId);
        Integer documentos = jdbc.queryForObject("select count(*) from documentoimplantacao where marcoid = ?", Integer.class, marcoId);
        Boolean concluido = jdbc.queryForObject("select concluido from marcoimplantacao where id = ?", Boolean.class, marcoId);
        if (trabalho > 0 || documentos > 0 || Boolean.TRUE.equals(concluido)) throw new IllegalArgumentException("Esta subetapa já tem progresso ou evidências e não pode ser excluída");
        jdbc.update("delete from atividadeimplantacao where marcoid = ?", marcoId);
        jdbc.update("delete from marcoimplantacao where id = ?", marcoId);
        return obter(projetoId);
    }

    @Transactional
    public Projeto criarUnidade(UUID projetoId, String nome) {
        obter(projetoId);
        exigirNomeUnidadeDisponivel(projetoId, null, nome);
        UUID unidadeId = UUID.randomUUID();
        jdbc.update("insert into unidadeimplantacao (id, projetoid, nome, ordem) values (?, ?, ?, (select coalesce(max(ordem), -1) + 1 from unidadeimplantacao where projetoid = ?))",
                unidadeId, projetoId, nome.trim(), projetoId);
        List<UUID> etapas = jdbc.query("select id from etapaimplantacao where projetoid = ?", (r, n) -> r.getObject("id", UUID.class), projetoId);
        for (UUID etapaId : etapas) {
            List<UUID> modelos = jdbc.query("select id from marcoimplantacao where etapaid = ? and unidadeid is null and padrao = true order by ordem",
                    (r, n) -> r.getObject("id", UUID.class), etapaId);
            for (UUID modeloId : modelos) copiarMarco(modeloId, unidadeId);
        }
        return obter(projetoId);
    }

    @Transactional
    public Projeto renomearUnidade(UUID projetoId, UUID unidadeId, String nome) {
        exigirUnidade(projetoId, unidadeId);
        exigirNomeUnidadeDisponivel(projetoId, unidadeId, nome);
        jdbc.update("update unidadeimplantacao set nome = ? where id = ?", nome.trim(), unidadeId);
        return obter(projetoId);
    }

    @Transactional
    public Projeto excluirUnidade(UUID projetoId, UUID unidadeId) {
        exigirUnidade(projetoId, unidadeId);
        Integer ordem = jdbc.queryForObject("select ordem from unidadeimplantacao where id = ?", Integer.class, unidadeId);
        if (ordem != null && ordem == 0) throw new IllegalArgumentException("A primeira frente do projeto não pode ser excluída");
        Integer filhas = jdbc.queryForObject("select count(*) from unidadeimplantacao where unidadepaiid = ?", Integer.class, unidadeId);
        if (filhas != null && filhas > 0) throw new IllegalArgumentException("Remova primeiro as frentes vinculadas a esta frente");
        Integer trabalho = jdbc.queryForObject("select count(*) from atividadeimplantacao a where a.unidadeid = ? and (a.estado <> 'PENDENTE' or exists (select 1 from documentoimplantacao d where d.atividadeid = a.id))", Integer.class, unidadeId);
        Integer marcos = jdbc.queryForObject("select count(*) from marcoimplantacao where unidadeid = ? and concluido = true", Integer.class, unidadeId);
        Integer documentosMarcos = jdbc.queryForObject("select count(*) from documentoimplantacao d join marcoimplantacao m on m.id = d.marcoid where m.unidadeid = ?", Integer.class, unidadeId);
        Integer celulas = jdbc.queryForObject("select count(*) from celulaimplantacao where unidadeid = ? and (datainicio is not null or prazo is not null or nullif(btrim(notas), '') is not null)", Integer.class, unidadeId);
        if ((trabalho != null && trabalho > 0) || (marcos != null && marcos > 0) || (documentosMarcos != null && documentosMarcos > 0) || (celulas != null && celulas > 0))
            throw new IllegalArgumentException("Esta frente já tem progresso, prazo, notas ou evidências. Remova esses dados antes de excluí-la");
        jdbc.update("delete from atividadeimplantacao where unidadeid = ?", unidadeId);
        jdbc.update("delete from unidadeimplantacao where id = ?", unidadeId);
        jdbc.update("update unidadeimplantacao set ordem = ordem - 1 where projetoid = ? and ordem > ?", projetoId, ordem);
        return obter(projetoId);
    }

    private void exigirNomeUnidadeDisponivel(UUID projetoId, UUID unidadeId, String nome) {
        Integer existe = jdbc.queryForObject("select count(*) from unidadeimplantacao where projetoid = ? and lower(nome) = lower(?) and id is distinct from ?", Integer.class,
                projetoId, nome.trim(), unidadeId);
        if (existe != null && existe > 0) throw new IllegalArgumentException("Já existe uma frente com este nome no projeto");
    }

    @Transactional
    public Projeto atualizarEtapa(UUID projetoId, UUID etapaId, String nome, BigDecimal peso) {
        exigirEtapa(projetoId, etapaId);
        if (peso == null || peso.signum() < 0 || peso.compareTo(BigDecimal.valueOf(100)) > 0)
            throw new IllegalArgumentException("O impacto deve ficar entre 0% e 100%");
        BigDecimal alocado = jdbc.queryForObject("select coalesce(sum(peso), 0) from etapaimplantacao where projetoid = ? and id <> ?", BigDecimal.class, projetoId, etapaId);
        if (alocado != null && alocado.add(peso).compareTo(BigDecimal.valueOf(100)) > 0)
            throw new IllegalArgumentException("Impacto acima do disponível. Restam " + BigDecimal.valueOf(100).subtract(alocado) + "% para alocar");
        jdbc.update("update etapaimplantacao set nome = ?, peso = ? where id = ?", nome.trim(), peso, etapaId);
        return obter(projetoId);
    }

    @Transactional
    public Projeto configurarAplicacao(UUID projetoId, UUID etapaId, boolean todas, List<UUID> frentes) {
        exigirEtapa(projetoId, etapaId);
        List<UUID> selecionadas = frentes == null ? List.of() : frentes.stream().distinct().toList();
        List<UUID> existentes = jdbc.query("select id from unidadeimplantacao where projetoid = ?", (r, n) -> r.getObject("id", UUID.class), projetoId);
        if (!todas && (selecionadas.isEmpty() || !existentes.containsAll(selecionadas)))
            throw new IllegalArgumentException("Selecione ao menos uma frente de execução deste projeto");
        if (!todas) {
            for (UUID frente : existentes) {
                if (selecionadas.contains(frente)) continue;
                Celula celula = montarCelula(etapaId, frente);
                Integer evidencias = jdbc.queryForObject("select count(*) from documentoimplantacao d left join atividadeimplantacao a on a.id = d.atividadeid left join marcoimplantacao m on m.id = d.marcoid where coalesce(a.etapaid, m.etapaid) = ? and coalesce(a.unidadeid, m.unidadeid) = ?", Integer.class, etapaId, frente);
                if (celula.concluidas() > 0 || !celula.tarefas().isEmpty() || celula.datainicio() != null || celula.prazo() != null ||
                        celula.notas() != null && !celula.notas().isBlank() || evidencias != null && evidencias > 0)
                    throw new IllegalArgumentException("A frente " + frente + " já tem trabalho ou evidências nesta etapa");
            }
        }
        jdbc.update("update etapaimplantacao set valetodasfrentes = ? where id = ?", todas, etapaId);
        jdbc.update("delete from aplicacaoetapafrente where etapaid = ?", etapaId);
        if (!todas) for (UUID frente : selecionadas)
            jdbc.update("insert into aplicacaoetapafrente (etapaid, unidadeid) values (?, ?)", etapaId, frente);
        return obter(projetoId);
    }

    @Transactional
    public Projeto criarMarco(UUID projetoId, UUID etapaId, UUID unidadeId, String nome, boolean padrao) {
        exigirEtapa(projetoId, etapaId);
        if (unidadeId != null) { exigirUnidade(projetoId, unidadeId); exigirAplicacao(etapaId, unidadeId); }
        UUID marcoId = UUID.randomUUID();
        jdbc.update("insert into marcoimplantacao (id, etapaid, unidadeid, nome, padrao, ordem) values (?, ?, ?, ?, ?, (select count(*) from marcoimplantacao where etapaid = ? and unidadeid is not distinct from ?))",
                marcoId, etapaId, unidadeId, nome.trim(), padrao && unidadeId == null, etapaId, unidadeId);
        if (unidadeId == null && padrao) {
            for (Unidade unidade : obter(projetoId).unidades()) copiarMarco(marcoId, unidade.id());
        }
        return obter(projetoId);
    }

    @Transactional
    public Projeto definirPadrao(UUID projetoId, UUID marcoId, boolean padrao) {
        UUID etapaId = etapaDoMarco(projetoId, marcoId);
        Integer template = jdbc.queryForObject("select count(*) from marcoimplantacao where id = ? and unidadeid is null", Integer.class, marcoId);
        if (template == null || template == 0) throw new IllegalArgumentException("Apenas marcos do módulo podem ser padrão");
        jdbc.update("update marcoimplantacao set padrao = ? where id = ?", padrao, marcoId);
        if (padrao) {
            for (Unidade unidade : obter(projetoId).unidades()) copiarMarco(marcoId, unidade.id());
        }
        return obter(projetoId);
    }

    private void copiarMarco(UUID modeloId, UUID unidadeId) {
        UUID etapaId = jdbc.queryForObject("select etapaid from marcoimplantacao where id = ?", UUID.class, modeloId);
        String nome = jdbc.queryForObject("select nome from marcoimplantacao where id = ?", String.class, modeloId);
        Integer existe = jdbc.queryForObject("select count(*) from marcoimplantacao where etapaid = ? and unidadeid = ? and nome = ?", Integer.class,
                etapaId, unidadeId, nome);
        if (existe != null && existe > 0) return;
        UUID novoId = UUID.randomUUID();
        jdbc.update("insert into marcoimplantacao (id, etapaid, unidadeid, nome, padrao, ordem) values (?, ?, ?, ?, true, (select count(*) from marcoimplantacao where etapaid = ? and unidadeid = ?))",
                novoId, etapaId, unidadeId, nome, etapaId, unidadeId);
        List<String> tarefas = jdbc.query("select titulo from tarefamodeloimplantacao where marcoid = ? order by ordem", (r, n) -> r.getString("titulo"), modeloId);
        for (int i = 0; i < tarefas.size(); i++) inserirAtividade(etapaId, unidadeId, novoId, tarefas.get(i), i);
    }

    @Transactional
    public Projeto criarTarefa(UUID projetoId, UUID etapaId, UUID unidadeId, UUID marcoId, String titulo) {
        exigirEtapa(projetoId, etapaId);
        if (unidadeId != null) { exigirUnidade(projetoId, unidadeId); exigirAplicacao(etapaId, unidadeId); }
        if (marcoId != null) {
            UUID etapaMarco = etapaDoMarco(projetoId, marcoId);
            if (!etapaMarco.equals(etapaId)) throw new IllegalArgumentException("Marco não pertence à etapa");
            UUID unidadeMarco = jdbc.queryForObject("select unidadeid from marcoimplantacao where id = ?", UUID.class, marcoId);
            if (!java.util.Objects.equals(unidadeMarco, unidadeId)) throw new IllegalArgumentException("Marco não pertence à frente");
        }
        if (unidadeId == null) {
            if (marcoId == null) throw new IllegalArgumentException("Escolha um marco do módulo");
            jdbc.update("insert into tarefamodeloimplantacao (id, marcoid, titulo, ordem) values (?, ?, ?, (select count(*) from tarefamodeloimplantacao where marcoid = ?))",
                    UUID.randomUUID(), marcoId, titulo.trim(), marcoId);
            Boolean padrao = jdbc.queryForObject("select padrao from marcoimplantacao where id = ?", Boolean.class, marcoId);
            if (Boolean.TRUE.equals(padrao)) {
                List<UUID> copias = jdbc.query("select id from marcoimplantacao where etapaid = ? and unidadeid is not null and nome = (select nome from marcoimplantacao where id = ?) and padrao = true",
                        (r, n) -> r.getObject("id", UUID.class), etapaId, marcoId);
                for (UUID copia : copias) {
                    UUID destino = jdbc.queryForObject("select unidadeid from marcoimplantacao where id = ?", UUID.class, copia);
                    Integer ordem = jdbc.queryForObject("select count(*) from atividadeimplantacao where marcoid = ?", Integer.class, copia);
                    inserirAtividade(etapaId, destino, copia, titulo.trim(), ordem == null ? 0 : ordem);
                }
            }
        } else {
            Integer ordem = jdbc.queryForObject("select count(*) from atividadeimplantacao where etapaid = ? and unidadeid = ? and marcoid is not distinct from ?", Integer.class,
                    etapaId, unidadeId, marcoId);
            inserirAtividade(etapaId, unidadeId, marcoId, titulo.trim(), ordem == null ? 0 : ordem);
        }
        return obter(projetoId);
    }

    @Transactional
    public Projeto criarTarefaTodasFrentes(UUID projetoId, UUID etapaId, String titulo) {
        exigirEtapa(projetoId, etapaId);
        List<UUID> frentes = jdbc.query("select u.id from unidadeimplantacao u join etapaimplantacao e on e.projetoid = u.projetoid and e.id = ? where u.projetoid = ? and (e.valetodasfrentes or exists (select 1 from aplicacaoetapafrente a where a.etapaid = e.id and a.unidadeid = u.id)) order by u.ordem",
                (r, n) -> r.getObject("id", UUID.class), etapaId, projetoId);
        if (frentes.isEmpty()) throw new IllegalArgumentException("Esta etapa não possui frentes aplicáveis");
        for (UUID frente : frentes) {
            Integer ordem = jdbc.queryForObject("select count(*) from atividadeimplantacao where etapaid = ? and unidadeid = ? and marcoid is null",
                    Integer.class, etapaId, frente);
            inserirAtividade(etapaId, frente, null, titulo.trim(), ordem == null ? 0 : ordem);
        }
        return obter(projetoId);
    }

    private void inserirAtividade(UUID etapaId, UUID unidadeId, UUID marcoId, String titulo, int ordem) {
        jdbc.update("insert into atividadeimplantacao (id, etapaid, unidadeid, marcoid, titulo, tipo, prioridade, peso, ordem) values (?, ?, ?, ?, ?, 'VALIDACAO', 'MEDIA', 1, ?)",
                UUID.randomUUID(), etapaId, unidadeId, marcoId, titulo, ordem);
    }

    @Transactional
    public Projeto concluirMarco(UUID projetoId, UUID marcoId, boolean concluido) {
        etapaDoMarco(projetoId, marcoId);
        Integer tarefas = jdbc.queryForObject("select count(*) from atividadeimplantacao where marcoid = ?", Integer.class, marcoId);
        if (tarefas != null && tarefas > 0) throw new IllegalArgumentException("Conclua as tarefas do marco primeiro");
        jdbc.update("update marcoimplantacao set concluido = ? where id = ?", concluido, marcoId);
        return obter(projetoId);
    }

    @Transactional
    public Projeto atualizarCelula(UUID projetoId, UUID etapaId, UUID unidadeId, LocalDate inicio, LocalDate prazo, BigDecimal peso, String notas) {
        exigirEtapa(projetoId, etapaId); exigirUnidade(projetoId, unidadeId); exigirAplicacao(etapaId, unidadeId);
        if (inicio != null && prazo != null && prazo.isBefore(inicio)) throw new IllegalArgumentException("O prazo deve ser igual ou posterior ao início");
        jdbc.update("insert into celulaimplantacao (etapaid, unidadeid, datainicio, prazo, peso, notas) values (?, ?, ?, ?, ?, ?) on conflict (etapaid, unidadeid) do update set datainicio = excluded.datainicio, prazo = excluded.prazo, peso = excluded.peso, notas = excluded.notas",
                etapaId, unidadeId, inicio, prazo, peso, notas);
        return obter(projetoId);
    }

    @Transactional
    public Projeto definirImpeditiva(UUID projetoId, UUID tarefaId, boolean impeditiva) {
        Integer existe = jdbc.queryForObject("select count(*) from atividadeimplantacao a join etapaimplantacao e on e.id = a.etapaid where a.id = ? and e.projetoid = ?", Integer.class, tarefaId, projetoId);
        if (existe == null || existe == 0) throw new IllegalArgumentException("Tarefa não encontrada neste projeto");
        jdbc.update("update atividadeimplantacao set impeditiva = ? where id = ?", impeditiva, tarefaId);
        return obter(projetoId);
    }

    @Transactional
    public Projeto excluirTarefa(UUID projetoId, UUID tarefaId) {
        Integer atividade = jdbc.queryForObject("select count(*) from atividadeimplantacao a join etapaimplantacao e on e.id = a.etapaid where a.id = ? and e.projetoid = ?", Integer.class, tarefaId, projetoId);
        if (atividade != null && atividade > 0) {
            Integer documentos = jdbc.queryForObject("select count(*) from documentoimplantacao where atividadeid = ?", Integer.class, tarefaId);
            if (documentos != null && documentos > 0) throw new IllegalArgumentException("Tarefa com documentos não pode ser excluída");
            jdbc.update("delete from atividadeimplantacao where id = ?", tarefaId);
        } else {
            jdbc.update("delete from tarefamodeloimplantacao where id = ? and marcoid in (select m.id from marcoimplantacao m join etapaimplantacao e on e.id = m.etapaid where e.projetoid = ?)", tarefaId, projetoId);
        }
        return obter(projetoId);
    }

    private void exigirModulo(UUID projetoId, UUID moduloId) {
        Integer existe = jdbc.queryForObject("select count(*) from moduloimplantacao where id = ? and projetoid = ?", Integer.class, moduloId, projetoId);
        if (existe == null || existe == 0) throw new IllegalArgumentException("Módulo não pertence ao projeto");
    }

    private void exigirEtapa(UUID projetoId, UUID etapaId) {
        Integer existe = jdbc.queryForObject("select count(*) from etapaimplantacao where id = ? and projetoid = ?", Integer.class, etapaId, projetoId);
        if (existe == null || existe == 0) throw new IllegalArgumentException("Etapa não pertence ao projeto");
    }

    private void exigirUnidade(UUID projetoId, UUID unidadeId) {
        Integer existe = jdbc.queryForObject("select count(*) from unidadeimplantacao where id = ? and projetoid = ?", Integer.class, unidadeId, projetoId);
        if (existe == null || existe == 0) throw new IllegalArgumentException("Frente não pertence ao projeto");
    }

    private void exigirAplicacao(UUID etapaId, UUID unidadeId) {
        Boolean aplicada = jdbc.queryForObject("select e.valetodasfrentes or exists (select 1 from aplicacaoetapafrente f where f.etapaid = e.id and f.unidadeid = ?) from etapaimplantacao e where e.id = ?",
                Boolean.class, unidadeId, etapaId);
        if (!Boolean.TRUE.equals(aplicada)) throw new IllegalArgumentException("Esta etapa não se aplica à frente de execução selecionada");
    }

    private UUID etapaDoMarco(UUID projetoId, UUID marcoId) {
        List<UUID> etapas = jdbc.query("select e.id from marcoimplantacao m join etapaimplantacao e on e.id = m.etapaid where m.id = ? and e.projetoid = ?",
                (r, n) -> r.getObject("id", UUID.class), marcoId, projetoId);
        if (etapas.isEmpty()) throw new IllegalArgumentException("Marco não pertence ao projeto");
        return etapas.getFirst();
    }
}
