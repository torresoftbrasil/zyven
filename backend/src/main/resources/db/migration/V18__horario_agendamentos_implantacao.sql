alter table atividadeimplantacao add column horaplanejada time;
alter table atividadeimplantacao add constraint ckatividadehora check (horaplanejada is null or dataplanejada is not null);
create index ixatividadeagenda on atividadeimplantacao(dataplanejada, horaplanejada) where dataplanejada is not null;
