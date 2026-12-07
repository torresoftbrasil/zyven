create table moduloimplantacao (
    id uuid primary key,
    projetoid uuid not null references projetoimplantacao(id) on delete cascade,
    nome varchar(180) not null,
    ordem integer not null default 0,
    unique (projetoid, nome)
);
create index ixmoduloprojeto on moduloimplantacao(projetoid, ordem);

insert into moduloimplantacao (id, projetoid, nome)
select gen_random_uuid(), id, 'Módulo principal' from projetoimplantacao;

alter table etapaimplantacao add column moduloid uuid references moduloimplantacao(id);
update etapaimplantacao e set moduloid = m.id from moduloimplantacao m where m.projetoid = e.projetoid;
alter table etapaimplantacao alter column moduloid set not null;
create index ixetapamodulo on etapaimplantacao(moduloid, ordem);

update unidadeimplantacao set ordem = ordem + 1;
insert into unidadeimplantacao (id, projetoid, nome, ordem)
select gen_random_uuid(), p.id, 'Prefeitura (Sede)', 0 from projetoimplantacao p;

create table marcoimplantacao (
    id uuid primary key,
    etapaid uuid not null references etapaimplantacao(id) on delete cascade,
    unidadeid uuid references unidadeimplantacao(id) on delete cascade,
    nome varchar(180) not null,
    padrao boolean not null default false,
    concluido boolean not null default false,
    ordem integer not null default 0
);
create index ixmarcoetapaunidade on marcoimplantacao(etapaid, unidadeid, ordem);

create table tarefamodeloimplantacao (
    id uuid primary key,
    marcoid uuid not null references marcoimplantacao(id) on delete cascade,
    titulo varchar(180) not null,
    ordem integer not null default 0
);
alter table atividadeimplantacao add column marcoid uuid references marcoimplantacao(id) on delete set null;
create index ixatividademarco on atividadeimplantacao(marcoid);

create table celulaimplantacao (
    etapaid uuid not null references etapaimplantacao(id) on delete cascade,
    unidadeid uuid not null references unidadeimplantacao(id) on delete cascade,
    estado varchar(20) not null default 'PENDENTE' check (estado in ('PENDENTE', 'EM_ANDAMENTO', 'BLOQUEADA', 'CONCLUIDA')),
    prazo date,
    peso numeric(7,2) not null default 1 check (peso > 0),
    notas text,
    primary key (etapaid, unidadeid)
);
