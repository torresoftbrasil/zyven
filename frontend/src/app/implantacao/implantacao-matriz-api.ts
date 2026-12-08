import { Injectable } from '@angular/core';

export type EstadoMatriz = 'PENDENTE' | 'EM_ANDAMENTO' | 'BLOQUEADA' | 'CONCLUIDA' | 'NAO_APLICA';
export interface DocumentoMatriz { id: string; nome: string; tipo: string; }
export interface TarefaMatriz { id: string; titulo: string; estado: EstadoMatriz | 'MODELO'; descricao: string | null; dataplanejada: string | null; horaplanejada: string | null; datalimite: string | null; impeditiva: boolean; documentos: DocumentoMatriz[]; }
export interface MarcoMatriz { id: string; nome: string; padrao: boolean; concluido: boolean; concluidas: number; total: number; tarefas: TarefaMatriz[]; documentos: DocumentoMatriz[]; }
export interface CelulaMatriz { unidadeid: string; estado: EstadoMatriz; datainicio: string | null; prazo: string | null; peso: number; notas: string | null; progresso: number; concluidas: number; total: number; marcos: MarcoMatriz[]; tarefas: TarefaMatriz[]; }
export interface EtapaMatriz { id: string; nome: string; peso: number; progresso: number; valetodasfrentes: boolean; frentesaplicadas: string[]; modelos: MarcoMatriz[]; celulas: CelulaMatriz[]; }
export interface ModuloMatriz { id: string; nome: string; progresso: number; etapas: EtapaMatriz[]; }
export interface UnidadeMatriz { id: string; nome: string; ordem: number; }
export interface ProjetoMatriz { id: string; nome: string; progresso: number; unidades: UnidadeMatriz[]; modulos: ModuloMatriz[]; }

@Injectable({ providedIn: 'root' })
export class ImplantacaoMatrizApi {
  private readonly base = '/api/implantacoes/matriz';
  listar(): Promise<ProjetoMatriz[]> { return this.request(this.base); }
  obter(projetoId: string): Promise<ProjetoMatriz> { return this.request(`${this.base}/${projetoId}`); }
  criarModulo(projetoId: string, nome: string): Promise<ProjetoMatriz> { return this.request(`${this.base}/${projetoId}/modulos`, 'POST', { nome }); }
  renomearModulo(projetoId: string, moduloId: string, nome: string): Promise<ProjetoMatriz> { return this.request(`${this.base}/${projetoId}/modulos/${moduloId}`, 'PATCH', { nome }); }
  criarEtapa(projetoId: string, moduloId: string, nome: string): Promise<ProjetoMatriz> { return this.request(`${this.base}/${projetoId}/modulos/${moduloId}/etapas`, 'POST', { nome }); }
  excluirEtapa(projetoId: string, etapaId: string): Promise<ProjetoMatriz> { return this.request(`${this.base}/${projetoId}/etapas/${etapaId}`, 'DELETE'); }
  atualizarEtapa(projetoId: string, etapaId: string, nome: string, peso: number): Promise<ProjetoMatriz> { return this.request(`${this.base}/${projetoId}/etapas/${etapaId}`, 'PATCH', { nome, peso }); }
  configurarAplicacao(projetoId: string, etapaId: string, valetodasfrentes: boolean, frentesaplicadas: string[]): Promise<ProjetoMatriz> {
    return this.request(`${this.base}/${projetoId}/etapas/${etapaId}/aplicacao`, 'PATCH', { valetodasfrentes, frentesaplicadas });
  }
  criarUnidade(projetoId: string, nome: string): Promise<ProjetoMatriz> { return this.request(`${this.base}/${projetoId}/unidades`, 'POST', { nome }); }
  renomearUnidade(projetoId: string, unidadeId: string, nome: string): Promise<ProjetoMatriz> { return this.request(`${this.base}/${projetoId}/unidades/${unidadeId}`, 'PATCH', { nome }); }
  excluirUnidade(projetoId: string, unidadeId: string): Promise<ProjetoMatriz> { return this.request(`${this.base}/${projetoId}/unidades/${unidadeId}`, 'DELETE'); }
  criarMarco(projetoId: string, etapaId: string, unidadeid: string | null, nome: string, padrao: boolean): Promise<ProjetoMatriz> {
    return this.request(`${this.base}/${projetoId}/etapas/${etapaId}/marcos`, 'POST', { unidadeid, nome, padrao });
  }
  excluirMarco(projetoId: string, marcoId: string): Promise<ProjetoMatriz> { return this.request(`${this.base}/${projetoId}/marcos/${marcoId}`, 'DELETE'); }
  definirPadrao(projetoId: string, marcoId: string, padrao: boolean): Promise<ProjetoMatriz> {
    return this.request(`${this.base}/${projetoId}/marcos/${marcoId}/padrao`, 'PATCH', { padrao });
  }
  concluirMarco(projetoId: string, marcoId: string, concluido: boolean): Promise<ProjetoMatriz> {
    return this.request(`${this.base}/${projetoId}/marcos/${marcoId}/conclusao`, 'PATCH', { concluido });
  }
  criarTarefa(projetoId: string, etapaId: string, unidadeid: string | null, marcoid: string | null, titulo: string): Promise<ProjetoMatriz> {
    return this.request(`${this.base}/${projetoId}/etapas/${etapaId}/tarefas`, 'POST', { unidadeid, marcoid, titulo });
  }
  criarTarefaTodasFrentes(projetoId: string, etapaId: string, titulo: string): Promise<ProjetoMatriz> {
    return this.request(`${this.base}/${projetoId}/etapas/${etapaId}/tarefas/todasfrentes`, 'POST', { titulo });
  }
  atualizarTarefa(projetoId: string, tarefaId: string, estado: EstadoMatriz): Promise<ProjetoMatriz> {
    return this.request(`${this.base}/${projetoId}/tarefas/${tarefaId}`, 'PATCH', { estado });
  }
  definirImpeditiva(projetoId: string, tarefaId: string, impeditiva: boolean): Promise<ProjetoMatriz> {
    return this.request(`${this.base}/${projetoId}/tarefas/${tarefaId}/impedimento`, 'PATCH', { impeditiva });
  }
  excluirTarefa(projetoId: string, tarefaId: string): Promise<ProjetoMatriz> {
    return this.request(`${this.base}/${projetoId}/tarefas/${tarefaId}`, 'DELETE');
  }
  atualizarCelula(projetoId: string, etapaId: string, unidadeId: string, valores: Pick<CelulaMatriz, 'datainicio' | 'prazo' | 'peso' | 'notas'>): Promise<ProjetoMatriz> {
    return this.request(`${this.base}/${projetoId}/etapas/${etapaId}/unidades/${unidadeId}`, 'PATCH', valores);
  }
  private async request<T>(url: string, method = 'GET', body?: unknown): Promise<T> {
    const resposta = await fetch(url, { method, credentials: 'same-origin', headers: body ? { 'Content-Type': 'application/json' } : undefined, body: body ? JSON.stringify(body) : undefined });
    if (!resposta.ok) { const erro = await resposta.json().catch(() => null); throw new Error(erro?.message ?? 'Não foi possível concluir a operação.'); }
    return resposta.json() as Promise<T>;
  }
}
