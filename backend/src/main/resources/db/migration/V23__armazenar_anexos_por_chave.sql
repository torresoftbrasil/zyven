alter table documentoimplantacao add column chavearquivo uuid unique;
alter table documentoimplantacao add column sha256 varchar(64);
alter table documentoimplantacao alter column conteudo drop not null;
alter table documentoimplantacao add constraint ckdocumentoarmazenamento check (
    (conteudo is not null and chavearquivo is null and sha256 is null)
    or (conteudo is null and chavearquivo is not null and sha256 is not null)
);
