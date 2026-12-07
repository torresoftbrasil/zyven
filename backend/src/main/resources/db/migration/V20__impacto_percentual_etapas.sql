alter table etapaimplantacao drop constraint etapaimplantacao_peso_check;
alter table etapaimplantacao add constraint cketapaimpacto check (peso >= 0 and peso <= 100);

with proporcoes as (
    select id, projetoid, row_number() over (partition by projetoid order by ordem, id) as posicao,
           trunc(100 * peso / sum(peso) over (partition by projetoid), 2) as base
    from etapaimplantacao
), ajustadas as (
    select id, case when posicao = 1 then base + 100 - sum(base) over (partition by projetoid) else base end as percentual
    from proporcoes
)
update etapaimplantacao e set peso = a.percentual from ajustadas a where e.id = a.id;
