create table projetoimplantacao (
    id uuid primary key,
    nome varchar(180) not null,
    descricao text,
    datacadastro timestamptz not null default now()
);

create table unidadeimplantacao (
    id uuid primary key,
    projetoid uuid not null references projetoimplantacao(id) on delete cascade,
    unidadepaiid uuid references unidadeimplantacao(id),
    nome varchar(180) not null,
    ordem integer not null default 0
);
create index ixunidadeprojeto on unidadeimplantacao(projetoid, ordem);

create table etapaimplantacao (
    id uuid primary key,
    projetoid uuid not null references projetoimplantacao(id) on delete cascade,
    nome varchar(180) not null,
    peso numeric(7,2) not null check (peso > 0),
    porunidade boolean not null default false,
    ordem integer not null default 0
);
create index ixetapaprojeto on etapaimplantacao(projetoid, ordem);

create table atividadeimplantacao (
    id uuid primary key,
    etapaid uuid not null references etapaimplantacao(id) on delete cascade,
    unidadeid uuid references unidadeimplantacao(id),
    titulo varchar(180) not null,
    descricao text,
    tipo varchar(24) not null check (tipo in ('VALIDACAO', 'TREINAMENTO', 'VISITA', 'DEMANDA', 'VIRADA', 'ACEITE', 'OUTRA')),
    prioridade varchar(16) not null default 'MEDIA' check (prioridade in ('BAIXA', 'MEDIA', 'ALTA', 'CRITICA')),
    estado varchar(20) not null default 'PENDENTE' check (estado in ('PENDENTE', 'EM_ANDAMENTO', 'BLOQUEADA', 'CONCLUIDA')),
    peso numeric(7,2) not null default 1 check (peso > 0),
    documentoobrigatorio boolean not null default false,
    dataplanejada date,
    datalimite date,
    dataconclusao date,
    ordem integer not null default 0,
    datacadastro timestamptz not null default now(),
    constraint ckatividadedatas check (datalimite is null or dataplanejada is null or datalimite >= dataplanejada)
);
create index ixatividadeetapa on atividadeimplantacao(etapaid, unidadeid, ordem);
create index ixatividadependente on atividadeimplantacao(estado, prioridade, datalimite);

create table documentoimplantacao (
    id uuid primary key,
    atividadeid uuid not null references atividadeimplantacao(id) on delete cascade,
    nome varchar(255) not null,
    tipo varchar(100) not null,
    tamanho bigint not null,
    conteudo bytea not null,
    datacadastro timestamptz not null default now()
);
create index ixdocumentoatividade on documentoimplantacao(atividadeid);
