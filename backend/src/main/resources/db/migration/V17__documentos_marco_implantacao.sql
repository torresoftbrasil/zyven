alter table documentoimplantacao alter column atividadeid drop not null;
alter table documentoimplantacao add column marcoid uuid references marcoimplantacao(id) on delete cascade;
alter table documentoimplantacao add constraint ckdocumentodestino check (
    (atividadeid is not null and marcoid is null)
    or (atividadeid is null and marcoid is not null and exigenciaid is null)
);
create index ixdocumentomarco on documentoimplantacao(marcoid);
