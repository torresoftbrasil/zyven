package br.com.zyven.implantacao.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

public final class ProgressoImplantacao {
    private ProgressoImplantacao() { }

    public static int percentual(List<Parcela> parcelas) {
        BigDecimal total = parcelas.stream().map(Parcela::peso).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.signum() == 0) return 0;
        BigDecimal feito = parcelas.stream()
                .map(parcela -> parcela.peso().multiply(BigDecimal.valueOf(parcela.percentual())).divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return feito.multiply(BigDecimal.valueOf(100)).divide(total, 0, RoundingMode.HALF_UP).intValue();
    }

    public record Parcela(BigDecimal peso, int percentual) { }
}
