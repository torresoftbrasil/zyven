alter table celulaimplantacao add column datainicio date;
alter table celulaimplantacao add constraint ckceluladatas check (prazo is null or datainicio is null or prazo >= datainicio);
alter table atividadeimplantacao add column impeditiva boolean not null default false;
