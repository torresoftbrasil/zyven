package br.com.zyven.implantacao.domain;

import java.math.BigDecimal;
import java.util.List;

public record PlanoImplantacao(String nome, String descricao, List<String> unidades, List<Etapa> etapas) {
    public record Etapa(String nome, BigDecimal peso, boolean porunidade, List<Atividade> atividades) { }
    public record Atividade(String titulo, String descricao, String tipo, String prioridade, BigDecimal peso, boolean documentoobrigatorio, List<String> exigencias) { }
}
