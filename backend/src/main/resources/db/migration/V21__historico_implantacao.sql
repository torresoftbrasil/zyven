create table historicoimplantacao (
    id bigint generated always as identity primary key,
    projetoid uuid not null,
    etapaid uuid,
    unidadeid uuid,
    entidade varchar(40) not null,
    acao varchar(12) not null,
    dados jsonb not null,
    dataevento timestamptz not null default clock_timestamp()
);
create index ixhistoricoprojetodata on historicoimplantacao(projetoid, dataevento desc);

create function registrarhistoricoimplantacao() returns trigger language plpgsql as $$
declare
    item jsonb;
    projeto uuid;
    etapa uuid;
    unidade uuid;
begin
    if tg_op = 'DELETE' then item := to_jsonb(old); else item := to_jsonb(new); end if;
    item := item - 'conteudo';
    if tg_table_name = 'atividadeimplantacao' then
        etapa := (item->>'etapaid')::uuid;
        unidade := (item->>'unidadeid')::uuid;
    elsif tg_table_name = 'marcoimplantacao' then
        etapa := (item->>'etapaid')::uuid;
        unidade := (item->>'unidadeid')::uuid;
    elsif tg_table_name = 'celulaimplantacao' then
        etapa := (item->>'etapaid')::uuid;
        unidade := (item->>'unidadeid')::uuid;
    elsif tg_table_name = 'documentoimplantacao' then
        if item->>'atividadeid' is not null then
            select a.etapaid, a.unidadeid into etapa, unidade from atividadeimplantacao a where a.id = (item->>'atividadeid')::uuid;
        else
            select m.etapaid, m.unidadeid into etapa, unidade from marcoimplantacao m where m.id = (item->>'marcoid')::uuid;
        end if;
    end if;
    select e.projetoid into projeto from etapaimplantacao e where e.id = etapa;
    if projeto is not null then
        insert into historicoimplantacao (projetoid, etapaid, unidadeid, entidade, acao, dados)
        values (projeto, etapa, unidade, tg_table_name, tg_op, item);
    end if;
    if tg_op = 'DELETE' then return old; else return new; end if;
end;
$$;

create trigger tghistoricoatividade after insert or update or delete on atividadeimplantacao for each row execute function registrarhistoricoimplantacao();
create trigger tghistoricomarco after insert or update or delete on marcoimplantacao for each row execute function registrarhistoricoimplantacao();
create trigger tghistoricocelula after insert or update or delete on celulaimplantacao for each row execute function registrarhistoricoimplantacao();
create trigger tghistoricodocumento after insert or update or delete on documentoimplantacao for each row execute function registrarhistoricoimplantacao();
