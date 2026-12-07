package br.com.zyven.implantacao.infrastructure;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.UUID;

import br.com.zyven.implantacao.domain.ProgressoImplantacao;
import br.com.zyven.implantacao.domain.PlanoImplantacao;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class ImplantacaoStore {
    private final JdbcTemplate jdbc;
    private final ArquivoImplantacaoStore arquivos;

    public ImplantacaoStore(JdbcTemplate jdbc, ArquivoImplantacaoStore arquivos) { this.jdbc = jdbc; this.arquivos = arquivos; }

    public record Projeto(UUID id, String nome, String descricao, int progresso, List<Etapa> etapas, List<Unidade> unidades, List<Exigencia> exigencias) { }
    public record Etapa(UUID id, String nome, BigDecimal peso, boolean porunidade, int progresso, List<Atividade> atividades) { }
    public record Unidade(UUID id, UUID unidadepaiid, String nome, int ordem) { }
    public record Atividade(UUID id, UUID etapaid, UUID unidadeid, String titulo, String descricao, String tipo,
                           String prioridade, String estado, BigDecimal peso, boolean documentoobrigatorio,
                           LocalDate dataplanejada, LocalTime horaplanejada, LocalDate datalimite, int ordem, List<Documento> documentos, List<Exigencia> exigencias) { }
    public record Exigencia(UUID id, String nome) { }
    public record Documento(UUID id, String nome, String tipo, long tamanho, UUID exigenciaid) { }
    public record Pendencia(UUID projetoId, String projeto, String etapa, String unidade, Atividade atividade) { }
    public record Compromisso(UUID projetoId, String projeto, String etapa, String unidade, Atividade atividade) { }
    public record Arquivo(String nome, String tipo, byte[] conteudo) { }

    @Transactional(readOnly = true)
    public List<Projeto> listar() {
        return jdbc.query("select id, nome, descricao from projetoimplantacao order by datacadastro desc", (rs, row) -> montarProjeto(rs));
    }

    @Transactional(readOnly = true)
    public Projeto obter(UUID id) {
        return jdbc.query("select id, nome, descricao from projetoimplantacao where id = ?", rs -> {
            if (!rs.next()) throw new IllegalArgumentException("Projeto não encontrado");
            return montarProjeto(rs);
        }, id);
    }

    private Projeto montarProjeto(ResultSet rs) throws SQLException {
        UUID id = rs.getObject("id", UUID.class);
        List<Unidade> unidades = jdbc.query("select id, unidadepaiid, nome, ordem from unidadeimplantacao where projetoid = ? order by ordem, nome",
                (r, row) -> new Unidade(r.getObject("id", UUID.class), r.getObject("unidadepaiid", UUID.class), r.getString("nome"), r.getInt("ordem")), id);
        List<Etapa> etapas = jdbc.query("select id, nome, peso, porunidade, valetodasfrentes from etapaimplantacao where projetoid = ? order by ordem, nome",
                (r, row) -> montarEtapa(r, unidades), id);
        List<Exigencia> exigencias = jdbc.query("select id, nome from exigenciaimplantacao where projetoid = ? order by nome",
                (r, row) -> new Exigencia(r.getObject("id", UUID.class), r.getString("nome")), id);
        BigDecimal concluido = etapas.stream().map(e -> e.peso().multiply(BigDecimal.valueOf(e.progresso())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        int progresso = Math.min(100, concluido.divide(BigDecimal.valueOf(100), 0, java.math.RoundingMode.HALF_UP).intValue());
        return new Projeto(id, rs.getString("nome"), rs.getString("descricao"), progresso, etapas, unidades, exigencias);
    }

    private Etapa montarEtapa(ResultSet rs, List<Unidade> unidades) throws SQLException {
        UUID id = rs.getObject("id", UUID.class);
        boolean porUnidade = rs.getBoolean("porunidade");
        Map<UUID, List<Documento>> documentos = jdbc.query("select d.atividadeid, d.id, d.nome, d.tipo, d.tamanho, d.exigenciaid from documentoimplantacao d join atividadeimplantacao a on a.id = d.atividadeid where a.etapaid = ? order by d.datacadastro",
                (r, row) -> new DocumentoDaAtividade(r.getObject("atividadeid", UUID.class),
                        new Documento(r.getObject("id", UUID.class), r.getString("nome"), r.getString("tipo"), r.getLong("tamanho"), r.getObject("exigenciaid", UUID.class))), id)
                .stream().collect(Collectors.groupingBy(DocumentoDaAtividade::atividadeid,
                        Collectors.mapping(DocumentoDaAtividade::documento, Collectors.toList())));
        Map<UUID, List<Exigencia>> exigencias = jdbc.query("select x.atividadeid, e.id, e.nome from exigenciaatividadeimplantacao x join exigenciaimplantacao e on e.id = x.exigenciaid join atividadeimplantacao a on a.id = x.atividadeid where a.etapaid = ? order by e.nome",
                (r, row) -> new ExigenciaDaAtividade(r.getObject("atividadeid", UUID.class),
                        new Exigencia(r.getObject("id", UUID.class), r.getString("nome"))), id)
                .stream().collect(Collectors.groupingBy(ExigenciaDaAtividade::atividadeid,
                        Collectors.mapping(ExigenciaDaAtividade::exigencia, Collectors.toList())));
        List<Atividade> atividades = jdbc.query("select * from atividadeimplantacao where etapaid = ? order by ordem, datacadastro",
                (r, row) -> montarAtividade(r, documentos.getOrDefault(r.getObject("id", UUID.class), List.of()),
                        exigencias.getOrDefault(r.getObject("id", UUID.class), List.of())), id);
        boolean todasFrentes = rs.getBoolean("valetodasfrentes");
        List<UUID> frentesAplicadas = todasFrentes ? unidades.stream().map(Unidade::id).toList() : jdbc.query(
                "select unidadeid from aplicacaoetapafrente where etapaid = ?", (r, row) -> r.getObject("unidadeid", UUID.class), id);
        List<Atividade> atividadesAplicadas = atividades.stream()
                .filter(a -> a.unidadeid() == null || frentesAplicadas.contains(a.unidadeid()))
                .filter(a -> a.horaplanejada() == null).toList();
        int progresso;
        if (porUnidade) {
            List<ProgressoImplantacao.Parcela> parcelas = unidades.stream()
                    .filter(u -> frentesAplicadas.contains(u.id()))
                    .filter(u -> atividadesAplicadas.stream().anyMatch(a -> u.id().equals(a.unidadeid())))
                    .map(u ->
                    new ProgressoImplantacao.Parcela(BigDecimal.ONE, progressoAtividades(atividadesAplicadas.stream()
                            .filter(a -> u.id().equals(a.unidadeid())).toList()))).toList();
            progresso = ProgressoImplantacao.percentual(parcelas);
        } else {
            progresso = progressoAtividades(atividadesAplicadas);
        }
        return new Etapa(id, rs.getString("nome"), rs.getBigDecimal("peso"), porUnidade, progresso, atividades);
    }

    private int progressoAtividades(List<Atividade> atividades) {
        return ProgressoImplantacao.percentual(atividades.stream()
                .map(a -> new ProgressoImplantacao.Parcela(a.peso(), a.estado().equals("CONCLUIDA") ? 100 : 0)).toList());
    }

    private record DocumentoDaAtividade(UUID atividadeid, Documento documento) { }
    private record ExigenciaDaAtividade(UUID atividadeid, Exigencia exigencia) { }

    private Atividade montarAtividade(ResultSet rs, List<Documento> documentos, List<Exigencia> exigencias) throws SQLException {
        UUID id = rs.getObject("id", UUID.class);
        return new Atividade(id, rs.getObject("etapaid", UUID.class), rs.getObject("unidadeid", UUID.class), rs.getString("titulo"),
                rs.getString("descricao"), rs.getString("tipo"), rs.getString("prioridade"), rs.getString("estado"),
                rs.getBigDecimal("peso"), rs.getBoolean("documentoobrigatorio"), data(rs, "dataplanejada"),
                rs.getObject("horaplanejada", LocalTime.class), data(rs, "datalimite"), rs.getInt("ordem"), documentos, exigencias);
    }

    private LocalDate data(ResultSet rs, String coluna) throws SQLException {
        java.sql.Date valor = rs.getDate(coluna);
        return valor == null ? null : valor.toLocalDate();
    }

    @Transactional
    public Projeto criarProjeto(String nome, String descricao) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into projetoimplantacao (id, nome, descricao) values (?, ?, ?)", id, nome.trim(), descricao);
        jdbc.update("insert into moduloimplantacao (id, projetoid, nome) values (?, ?, 'Módulo principal')", UUID.randomUUID(), id);
        jdbc.update("insert into unidadeimplantacao (id, projetoid, nome, ordem) values (?, ?, 'Prefeitura (Sede)', 0)", UUID.randomUUID(), id);
        return obter(id);
    }

    @Transactional
    public Projeto criarPlano(PlanoImplantacao plano) {
        if (plano.unidades().size() > 50 || plano.etapas().isEmpty() || plano.etapas().size() > 30)
            throw new IllegalArgumentException("O plano deve ter de 1 a 30 etapas e até 50 unidades");
        if (plano.etapas().stream().anyMatch(e -> e.atividades().size() > 40 || (e.porunidade() && plano.unidades().isEmpty())))
            throw new IllegalArgumentException("Cada etapa aceita até 40 atividades; etapas por unidade exigem unidades");
        BigDecimal impacto = plano.etapas().stream().map(PlanoImplantacao.Etapa::peso).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (impacto.compareTo(BigDecimal.valueOf(100)) > 0) throw new IllegalArgumentException("A soma dos impactos das etapas não pode passar de 100%");
        UUID projetoId = UUID.randomUUID();
        jdbc.update("insert into projetoimplantacao (id, nome, descricao) values (?, ?, ?)", projetoId, plano.nome().trim(), plano.descricao());
        UUID moduloId = UUID.randomUUID();
        jdbc.update("insert into moduloimplantacao (id, projetoid, nome) values (?, ?, 'Módulo principal')", moduloId, projetoId);
        jdbc.update("insert into unidadeimplantacao (id, projetoid, nome, ordem) values (?, ?, 'Prefeitura (Sede)', 0)", UUID.randomUUID(), projetoId);
        Map<String, UUID> exigencias = new java.util.HashMap<>();
        List<UUID> unidades = new java.util.ArrayList<>();
        for (int i = 0; i < plano.unidades().size(); i++) {
            UUID id = UUID.randomUUID(); unidades.add(id);
            jdbc.update("insert into unidadeimplantacao (id, projetoid, nome, ordem) values (?, ?, ?, ?)", id, projetoId, plano.unidades().get(i).trim(), i + 1);
        }
        for (int i = 0; i < plano.etapas().size(); i++) {
            PlanoImplantacao.Etapa etapa = plano.etapas().get(i);
            UUID etapaId = UUID.randomUUID();
            jdbc.update("insert into etapaimplantacao (id, projetoid, moduloid, nome, peso, porunidade, ordem) values (?, ?, ?, ?, ?, ?, ?)",
                    etapaId, projetoId, moduloId, etapa.nome().trim(), etapa.peso(), etapa.porunidade(), i);
            List<UUID> destinos = etapa.porunidade() ? unidades : java.util.Collections.singletonList(null);
            for (UUID unidadeId : destinos) {
                for (int j = 0; j < etapa.atividades().size(); j++) {
                    PlanoImplantacao.Atividade atividade = etapa.atividades().get(j);
                    UUID atividadeId = UUID.randomUUID();
                    jdbc.update("insert into atividadeimplantacao (id, etapaid, unidadeid, titulo, descricao, tipo, prioridade, peso, documentoobrigatorio, ordem) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                            atividadeId, etapaId, unidadeId, atividade.titulo().trim(), atividade.descricao(),
                            atividade.tipo(), atividade.prioridade(), atividade.peso(), atividade.documentoobrigatorio(), j);
                    for (String nome : atividade.exigencias() == null ? List.<String>of() : atividade.exigencias()) {
                        String limpo = nome == null ? "" : nome.trim();
                        if (limpo.isBlank() || limpo.length() > 180) throw new IllegalArgumentException("Nome de exigência inválido");
                        UUID exigenciaId = exigencias.get(limpo.toLowerCase(java.util.Locale.ROOT));
                        if (exigenciaId == null) {
                            exigenciaId = UUID.randomUUID();
                            jdbc.update("insert into exigenciaimplantacao (id, projetoid, nome) values (?, ?, ?)", exigenciaId, projetoId, limpo);
                            exigencias.put(limpo.toLowerCase(java.util.Locale.ROOT), exigenciaId);
                        }
                        jdbc.update("insert into exigenciaatividadeimplantacao (atividadeid, exigenciaid) values (?, ?) on conflict do nothing", atividadeId, exigenciaId);
                    }
                }
            }
        }
        return obter(projetoId);
    }

    @Transactional
    public Projeto criarEtapa(UUID projetoId, String nome, BigDecimal peso, boolean porUnidade) {
        obter(projetoId);
        validarImpacto(projetoId, null, peso);
        UUID moduloId = jdbc.queryForObject("select id from moduloimplantacao where projetoid = ? order by ordem limit 1", UUID.class, projetoId);
        jdbc.update("insert into etapaimplantacao (id, projetoid, moduloid, nome, peso, porunidade, ordem) values (?, ?, ?, ?, ?, ?, (select count(*) from etapaimplantacao where projetoid = ?))",
                UUID.randomUUID(), projetoId, moduloId, nome.trim(), peso, porUnidade, projetoId);
        return obter(projetoId);
    }

    @Transactional
    public Projeto atualizarEtapa(UUID projetoId, UUID etapaId, String nome, BigDecimal peso) {
        Projeto projeto = obter(projetoId);
        if (projeto.etapas().stream().noneMatch(e -> e.id().equals(etapaId)))
            throw new IllegalArgumentException("Etapa não pertence ao projeto");
        validarImpacto(projetoId, etapaId, peso);
        jdbc.update("update etapaimplantacao set nome = ?, peso = ? where id = ?", nome.trim(), peso, etapaId);
        return obter(projetoId);
    }

    private void validarImpacto(UUID projetoId, UUID etapaId, BigDecimal peso) {
        if (peso == null || peso.signum() < 0 || peso.compareTo(BigDecimal.valueOf(100)) > 0)
            throw new IllegalArgumentException("O impacto deve ficar entre 0% e 100%");
        BigDecimal alocado = etapaId == null
                ? jdbc.queryForObject("select coalesce(sum(peso), 0) from etapaimplantacao where projetoid = ?", BigDecimal.class, projetoId)
                : jdbc.queryForObject("select coalesce(sum(peso), 0) from etapaimplantacao where projetoid = ? and id <> ?", BigDecimal.class, projetoId, etapaId);
        if (alocado != null && alocado.add(peso).compareTo(BigDecimal.valueOf(100)) > 0)
            throw new IllegalArgumentException("Impacto acima do disponível. Restam " + BigDecimal.valueOf(100).subtract(alocado) + "% para alocar");
    }

    @Transactional
    public Projeto criarUnidade(UUID projetoId, String nome, UUID paiId) {
        Projeto projeto = obter(projetoId);
        if (paiId != null && projeto.unidades().stream().noneMatch(u -> u.id().equals(paiId)))
            throw new IllegalArgumentException("Unidade superior não pertence ao projeto");
        jdbc.update("insert into unidadeimplantacao (id, projetoid, unidadepaiid, nome, ordem) values (?, ?, ?, ?, (select count(*) from unidadeimplantacao where projetoid = ?))",
                UUID.randomUUID(), projetoId, paiId, nome.trim(), projetoId);
        return obter(projetoId);
    }

    @Transactional
    public Projeto criarAtividade(UUID projetoId, UUID etapaId, UUID unidadeId, String titulo, String descricao, String tipo,
                                 String prioridade, BigDecimal peso, boolean documentoObrigatorio, LocalDate planejada, LocalDate limite) {
        Projeto projeto = obter(projetoId);
        Etapa etapa = projeto.etapas().stream().filter(e -> e.id().equals(etapaId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Etapa não pertence ao projeto"));
        if (etapa.porunidade() != (unidadeId != null)) throw new IllegalArgumentException("Informe a unidade somente nas etapas por unidade");
        if (unidadeId != null && projeto.unidades().stream().noneMatch(u -> u.id().equals(unidadeId)))
            throw new IllegalArgumentException("Unidade não pertence ao projeto");
        if (!atividadeAplicada(etapaId, unidadeId)) throw new IllegalArgumentException("Esta etapa não se aplica à frente de execução selecionada");
        if (limite != null && planejada != null && limite.isBefore(planejada)) throw new IllegalArgumentException("Prazo anterior à data planejada");
        jdbc.update("insert into atividadeimplantacao (id, etapaid, unidadeid, titulo, descricao, tipo, prioridade, peso, documentoobrigatorio, dataplanejada, datalimite, ordem) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, (select count(*) from atividadeimplantacao where etapaid = ? and unidadeid is not distinct from ?))",
                UUID.randomUUID(), etapaId, unidadeId, titulo.trim(), descricao, tipo, prioridade, peso, documentoObrigatorio,
                planejada, limite, etapaId, unidadeId);
        return obter(projetoId);
    }

    @Transactional
    public Projeto agendarEtapa(UUID projetoId, UUID etapaId, UUID unidadeId, String titulo, String descricao,
                                String tipo, LocalDate data, LocalTime hora) {
        Projeto projeto = obter(projetoId);
        Etapa etapa = projeto.etapas().stream().filter(item -> item.id().equals(etapaId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Etapa não pertence ao projeto"));
        if (unidadeId == null || projeto.unidades().stream().noneMatch(item -> item.id().equals(unidadeId)))
            throw new IllegalArgumentException("Unidade não pertence ao projeto");
        if (!etapa.porunidade()) throw new IllegalArgumentException("Esta etapa não permite execução por unidade");
        if (!atividadeAplicada(etapaId, unidadeId)) throw new IllegalArgumentException("Esta etapa não se aplica à frente de execução selecionada");
        jdbc.update("insert into atividadeimplantacao (id, etapaid, unidadeid, titulo, descricao, tipo, prioridade, peso, documentoobrigatorio, dataplanejada, horaplanejada, ordem) values (?, ?, ?, ?, ?, ?, 'MEDIA', 1, false, ?, ?, (select count(*) from atividadeimplantacao where etapaid = ? and unidadeid = ?))",
                UUID.randomUUID(), etapaId, unidadeId, titulo.trim(), descricao, tipo, data, hora, etapaId, unidadeId);
        return obter(projetoId);
    }

    @Transactional
    public Projeto atualizarAtividade(UUID projetoId, UUID atividadeId, String estado, String descricao, LocalDate planejada, LocalDate limite, BigDecimal peso) {
        Projeto projeto = obter(projetoId);
        Atividade atividade = projeto.etapas().stream().flatMap(e -> e.atividades().stream())
                .filter(a -> a.id().equals(atividadeId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Atividade não pertence ao projeto"));
        if (limite != null && planejada != null && limite.isBefore(planejada)) throw new IllegalArgumentException("Prazo anterior à data planejada");
        if (estado.equals("CONCLUIDA") && atividade.documentoobrigatorio() && atividade.documentos().isEmpty())
            throw new IllegalArgumentException("Anexe o documento obrigatório antes de concluir");
        if (estado.equals("CONCLUIDA")) {
            List<String> faltantes = atividade.exigencias().stream()
                    .filter(e -> atividade.documentos().stream().noneMatch(d -> e.id().equals(d.exigenciaid())))
                    .map(Exigencia::nome).toList();
            if (!faltantes.isEmpty()) throw new IllegalArgumentException("Anexe as exigências pendentes: " + String.join(", ", faltantes));
        }
        jdbc.update("update atividadeimplantacao set estado = ?, descricao = ?, dataplanejada = ?, datalimite = ?, peso = coalesce(?, peso), dataconclusao = case when ? = 'CONCLUIDA' then current_date else null end where id = ?",
                estado, descricao, planejada, limite, peso, estado, atividadeId);
        return obter(projetoId);
    }

    @Transactional
    public Documento anexar(UUID projetoId, UUID atividadeId, String nome, String tipo, byte[] conteudo, UUID exigenciaId) {
        Projeto projeto = obter(projetoId);
        Atividade atividade = atividade(projeto, atividadeId);
        if (exigenciaId != null && atividade.exigencias().stream().noneMatch(e -> e.id().equals(exigenciaId)))
            throw new IllegalArgumentException("Exigência não vinculada a esta atividade");
        UUID id = UUID.randomUUID();
        var gravado = arquivos.gravar(id, conteudo);
        jdbc.update("insert into documentoimplantacao (id, atividadeid, exigenciaid, nome, tipo, tamanho, chavearquivo, sha256) values (?, ?, ?, ?, ?, ?, ?, ?)",
                id, atividadeId, exigenciaId, nome, tipo, conteudo.length, gravado.chave(), gravado.sha256());
        return new Documento(id, nome, tipo, conteudo.length, exigenciaId);
    }

    public Documento anexar(UUID projetoId, UUID atividadeId, String nome, String tipo, byte[] conteudo) {
        return anexar(projetoId, atividadeId, nome, tipo, conteudo, null);
    }

    @Transactional
    public Projeto criarExigencia(UUID projetoId, String nome) {
        Projeto projeto = obter(projetoId);
        String limpo = nome.trim();
        if (projeto.exigencias().stream().anyMatch(e -> e.nome().equalsIgnoreCase(limpo)))
            throw new IllegalArgumentException("Já existe uma exigência com esse nome no projeto");
        jdbc.update("insert into exigenciaimplantacao (id, projetoid, nome) values (?, ?, ?)", UUID.randomUUID(), projetoId, limpo);
        return obter(projetoId);
    }

    @Transactional
    public Projeto renomearExigencia(UUID projetoId, UUID exigenciaId, String nome) {
        Projeto projeto = obter(projetoId);
        exigirExigencia(projeto, exigenciaId);
        String limpo = nome.trim();
        if (projeto.exigencias().stream().anyMatch(e -> !e.id().equals(exigenciaId) && e.nome().equalsIgnoreCase(limpo)))
            throw new IllegalArgumentException("Já existe uma exigência com esse nome no projeto");
        jdbc.update("update exigenciaimplantacao set nome = ? where id = ?", limpo, exigenciaId);
        return obter(projetoId);
    }

    @Transactional
    public Projeto vincularExigencia(UUID projetoId, UUID atividadeId, UUID exigenciaId, boolean todasUnidades) {
        Projeto projeto = obter(projetoId);
        exigirExigencia(projeto, exigenciaId);
        Atividade atividade = atividade(projeto, atividadeId);
        Etapa etapa = projeto.etapas().stream().filter(e -> e.id().equals(atividade.etapaid())).findFirst().orElseThrow();
        List<Atividade> destinos = todasUnidades && etapa.porunidade()
                ? etapa.atividades().stream().filter(a -> a.titulo().equals(atividade.titulo())).toList()
                : List.of(atividade);
        for (Atividade destino : destinos) {
            jdbc.update("insert into exigenciaatividadeimplantacao (atividadeid, exigenciaid) values (?, ?) on conflict do nothing", destino.id(), exigenciaId);
            if (destino.estado().equals("CONCLUIDA") && destino.documentos().stream().noneMatch(d -> exigenciaId.equals(d.exigenciaid())))
                jdbc.update("update atividadeimplantacao set estado = 'EM_ANDAMENTO', dataconclusao = null where id = ?", destino.id());
        }
        return obter(projetoId);
    }

    @Transactional
    public Projeto desvincularExigencia(UUID projetoId, UUID atividadeId, UUID exigenciaId) {
        Projeto projeto = obter(projetoId);
        Atividade atividade = atividade(projeto, atividadeId);
        if (atividade.exigencias().stream().noneMatch(e -> e.id().equals(exigenciaId)))
            throw new IllegalArgumentException("Exigência não vinculada a esta atividade");
        if (atividade.documentos().stream().anyMatch(d -> exigenciaId.equals(d.exigenciaid())))
            throw new IllegalArgumentException("Esta exigência já possui documentos; mantenha o vínculo para preservar a identificação dos anexos");
        jdbc.update("delete from exigenciaatividadeimplantacao where atividadeid = ? and exigenciaid = ?", atividadeId, exigenciaId);
        return obter(projetoId);
    }

    private void exigirExigencia(Projeto projeto, UUID exigenciaId) {
        if (projeto.exigencias().stream().noneMatch(e -> e.id().equals(exigenciaId)))
            throw new IllegalArgumentException("Exigência não pertence ao projeto");
    }

    private Atividade atividade(Projeto projeto, UUID atividadeId) {
        return projeto.etapas().stream().flatMap(e -> e.atividades().stream()).filter(a -> a.id().equals(atividadeId))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Atividade não pertence ao projeto"));
    }

    @Transactional(readOnly = true)
    public Arquivo arquivo(UUID id) {
        return jdbc.query("select nome, tipo, conteudo, chavearquivo, sha256 from documentoimplantacao where id = ?", rs -> {
            if (!rs.next()) throw new IllegalArgumentException("Documento não encontrado");
            byte[] conteudo = rs.getBytes("conteudo");
            if (conteudo == null) conteudo = arquivos.ler(rs.getObject("chavearquivo", UUID.class), rs.getString("sha256"));
            return new Arquivo(rs.getString("nome"), rs.getString("tipo"), conteudo);
        }, id);
    }

    @Transactional(readOnly = true)
    public List<Pendencia> pendencias() {
        return listar().stream().flatMap(p -> p.etapas().stream().flatMap(e -> e.atividades().stream()
                .filter(a -> atividadeAplicada(e.id(), a.unidadeid()))
                .filter(a -> a.horaplanejada() == null)
                .filter(a -> !a.estado().equals("CONCLUIDA"))
                .map(a -> new Pendencia(p.id(), p.nome(), e.nome(), nomeUnidade(p, a.unidadeid()), a))))
                .sorted((a, b) -> {
                    int prioridade = Integer.compare(ordemPrioridade(b.atividade().prioridade()), ordemPrioridade(a.atividade().prioridade()));
                    if (prioridade != 0) return prioridade;
                    LocalDate ad = a.atividade().datalimite(), bd = b.atividade().datalimite();
                    return ad == null ? (bd == null ? 0 : 1) : (bd == null ? -1 : ad.compareTo(bd));
                }).toList();
    }

    @Transactional(readOnly = true)
    public List<Compromisso> agenda() {
        return listar().stream().flatMap(p -> p.etapas().stream().flatMap(e -> e.atividades().stream()
                .filter(a -> atividadeAplicada(e.id(), a.unidadeid()))
                .filter(a -> a.dataplanejada() != null)
                .map(a -> new Compromisso(p.id(), p.nome(), e.nome(), nomeUnidade(p, a.unidadeid()), a))))
                .sorted((a, b) -> {
                    int data = a.atividade().dataplanejada().compareTo(b.atividade().dataplanejada());
                    if (data != 0) return data;
                    return java.util.Comparator.nullsLast(LocalTime::compareTo).compare(a.atividade().horaplanejada(), b.atividade().horaplanejada());
                }).toList();
    }

    private boolean atividadeAplicada(UUID etapaId, UUID unidadeId) {
        if (unidadeId == null) return true;
        Boolean aplicada = jdbc.queryForObject("select e.valetodasfrentes or exists (select 1 from aplicacaoetapafrente f where f.etapaid = e.id and f.unidadeid = ?) from etapaimplantacao e where e.id = ?",
                Boolean.class, unidadeId, etapaId);
        return Boolean.TRUE.equals(aplicada);
    }

    private String nomeUnidade(Projeto projeto, UUID unidadeId) {
        return projeto.unidades().stream().filter(u -> u.id().equals(unidadeId)).map(Unidade::nome).findFirst().orElse(null);
    }

    private int ordemPrioridade(String prioridade) {
        return switch (prioridade) { case "CRITICA" -> 4; case "ALTA" -> 3; case "MEDIA" -> 2; default -> 1; };
    }
}
