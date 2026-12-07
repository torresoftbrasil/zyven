create table exigenciaimplantacao (
    id uuid primary key,
    projetoid uuid not null references projetoimplantacao(id) on delete cascade,
    nome varchar(180) not null,
    datacadastro timestamptz not null default now(),
    unique (projetoid, nome)
);

create table exigenciaatividadeimplantacao (
    atividadeid uuid not null references atividadeimplantacao(id) on delete cascade,
    exigenciaid uuid not null references exigenciaimplantacao(id) on delete cascade,
    primary key (atividadeid, exigenciaid)
);
create index ixexigenciaatividade on exigenciaatividadeimplantacao(exigenciaid);

alter table documentoimplantacao add column exigenciaid uuid references exigenciaimplantacao(id);
create index ixdocumentoexigencia on documentoimplantacao(exigenciaid);
