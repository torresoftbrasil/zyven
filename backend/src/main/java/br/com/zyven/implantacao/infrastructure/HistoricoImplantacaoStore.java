package br.com.zyven.implantacao.infrastructure;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class HistoricoImplantacaoStore {
    private final JdbcTemplate jdbc;
    private final MatrizImplantacaoStore matriz;
    private final ArquivoImplantacaoStore arquivos;

    public HistoricoImplantacaoStore(JdbcTemplate jdbc, MatrizImplantacaoStore matriz, ArquivoImplantacaoStore arquivos) {
        this.jdbc = jdbc; this.matriz = matriz; this.arquivos = arquivos;
    }

    public record Evento(String quando, String entidade, String acao, String etapa, String unidade, String dados) { }
    public record Evidencia(String quando, String etapa, String unidade, String nome, String tipo, String texto) { }
    public record Contexto(LocalDate inicio, LocalDate fim, List<MatrizImplantacaoStore.Projeto> estadoAtual,
                           List<Evento> eventos, List<Evidencia> evidencias, boolean eventosTruncados, boolean evidenciasTruncadas) { }

    @Transactional(readOnly = true)
    public Contexto consultar(LocalDate inicio, LocalDate fim, UUID projetoId) {
        if (inicio == null || fim == null || fim.isBefore(inicio) || inicio.isBefore(LocalDate.now().minusYears(5))
                || fim.isAfter(LocalDate.now().plusDays(1)) || fim.toEpochDay() - inicio.toEpochDay() > 366)
            throw new IllegalArgumentException("Informe um período válido de até 366 dias, nos últimos cinco anos");
        List<MatrizImplantacaoStore.Projeto> projetos = projetoId == null ? matriz.listar() : List.of(matriz.obter(projetoId));
        String filtro = projetoId == null ? "" : " and h.projetoid = ?";
        List<Object> parametros = new ArrayList<>(List.of(inicio, fim.plusDays(1)));
        if (projetoId != null) parametros.add(projetoId);
        List<Evento> eventos = jdbc.query("select h.dataevento, h.entidade, h.acao, e.nome etapa, u.nome unidade, h.dados::text dados "
                        + "from historicoimplantacao h left join etapaimplantacao e on e.id = h.etapaid "
                        + "left join unidadeimplantacao u on u.id = h.unidadeid "
                        + "where h.dataevento >= ? and h.dataevento < ?" + filtro + " order by h.dataevento desc limit 501",
                (r, n) -> new Evento(r.getObject("dataevento", OffsetDateTime.class).toString(), r.getString("entidade"),
                        r.getString("acao"), r.getString("etapa"), r.getString("unidade"), r.getString("dados")), parametros.toArray());
        String filtroDocumento = projetoId == null ? "" : " and e.projetoid = ?";
        List<Object> parametrosDocumento = new ArrayList<>(List.of(inicio, fim.plusDays(1)));
        if (projetoId != null) parametrosDocumento.add(projetoId);
        List<Evidencia> evidencias = jdbc.query("select d.datacadastro, d.nome, d.tipo, d.conteudo, d.chavearquivo, d.sha256, e.nome etapa, u.nome unidade "
                        + "from documentoimplantacao d left join atividadeimplantacao a on a.id = d.atividadeid "
                        + "left join marcoimplantacao m on m.id = d.marcoid "
                        + "join etapaimplantacao e on e.id = coalesce(a.etapaid, m.etapaid) "
                        + "left join unidadeimplantacao u on u.id = coalesce(a.unidadeid, m.unidadeid) "
                        + "where d.datacadastro >= ? and d.datacadastro < ?" + filtroDocumento + " order by d.datacadastro desc limit 61",
                (r, n) -> new Evidencia(r.getObject("datacadastro", OffsetDateTime.class).toString(), r.getString("etapa"),
                        r.getString("unidade"), r.getString("nome"), r.getString("tipo"),
                        extrairTexto(r.getString("tipo"), conteudo(r.getBytes("conteudo"),
                                r.getObject("chavearquivo", UUID.class), r.getString("sha256")))), parametrosDocumento.toArray());
        return new Contexto(inicio, fim, projetos, eventos.stream().limit(500).toList(), evidencias.stream().limit(60).toList(),
                eventos.size() > 500, evidencias.size() > 60);
    }

    private byte[] conteudo(byte[] legado, UUID chave, String sha256) {
        return legado != null ? legado : arquivos.ler(chave, sha256);
    }

    private String extrairTexto(String tipo, byte[] conteudo) {
        if (conteudo == null) return "Sem conteúdo legível";
        try {
            String texto;
            if ("text/plain".equals(tipo)) texto = new String(conteudo, StandardCharsets.UTF_8);
            else if ("application/pdf".equals(tipo)) {
                try (var pdf = Loader.loadPDF(conteudo)) { texto = new PDFTextStripper().getText(pdf); }
            } else if ("application/vnd.openxmlformats-officedocument.wordprocessingml.document".equals(tipo))
                texto = xmlNoZip(conteudo, "word/document.xml");
            else if ("application/vnd.oasis.opendocument.text".equals(tipo)) texto = xmlNoZip(conteudo, "content.xml");
            else return "Conteúdo visual/binário; nome e tipo disponíveis, texto ainda não extraído";
            texto = texto.replaceAll("\\s+", " ").trim();
            return texto.length() > 8000 ? texto.substring(0, 8000) + "… [texto truncado]" : texto;
        } catch (Exception erro) { return "Texto não extraído; consulte o anexo original"; }
    }

    private String xmlNoZip(byte[] conteudo, String caminho) throws Exception {
        try (var zip = new ZipInputStream(new ByteArrayInputStream(conteudo))) {
            ZipEntry entrada;
            while ((entrada = zip.getNextEntry()) != null) {
                if (entrada.getName().equals(caminho)) {
                    var fabrica = DocumentBuilderFactory.newInstance();
                    fabrica.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
                    fabrica.setFeature("http://xml.org/sax/features/external-general-entities", false);
                    fabrica.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
                    fabrica.setExpandEntityReferences(false);
                    return fabrica.newDocumentBuilder().parse(zip).getDocumentElement().getTextContent();
                }
            }
        }
        throw new IOException("Conteúdo XML não encontrado");
    }
}
