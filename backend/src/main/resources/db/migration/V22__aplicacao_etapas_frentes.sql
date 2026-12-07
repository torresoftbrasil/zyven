alter table etapaimplantacao add column valetodasfrentes boolean not null default true;

create table aplicacaoetapafrente (
    etapaid uuid not null references etapaimplantacao(id) on delete cascade,
    unidadeid uuid not null references unidadeimplantacao(id) on delete cascade,
    primary key (etapaid, unidadeid)
);
create index ixaplicacaofrente on aplicacaoetapafrente(unidadeid);
