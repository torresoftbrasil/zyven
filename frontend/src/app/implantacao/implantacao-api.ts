import { Injectable, signal } from '@angular/core';

export type EstadoAtividade = 'PENDENTE' | 'EM_ANDAMENTO' | 'BLOQUEADA' | 'CONCLUIDA';
export type PrioridadeAtividade = 'BAIXA' | 'MEDIA' | 'ALTA' | 'CRITICA';
export type TipoAtividade = 'VALIDACAO' | 'TREINAMENTO' | 'VISITA' | 'DEMANDA' | 'VIRADA' | 'ACEITE' | 'OUTRA';
export interface DocumentoImplantacao { id: string; nome: string; tipo: string; tamanho: number; exigenciaid: string | null; }
export interface ExigenciaImplantacao { id: string; nome: string; }
export interface AtividadeImplantacao {
  id: string; etapaid: string; unidadeid: string | null; titulo: string; descricao: string | null;
  tipo: TipoAtividade; prioridade: PrioridadeAtividade; estado: EstadoAtividade; peso: number;
  documentoobrigatorio: boolean; dataplanejada: string | null; horaplanejada?: string | null; datalimite: string | null;
  ordem: number; documentos: DocumentoImplantacao[]; exigencias: ExigenciaImplantacao[];
}
export interface EtapaImplantacao { id: string; nome: string; peso: number; porunidade: boolean; progresso: number; atividades: AtividadeImplantacao[]; }
export interface UnidadeImplantacao { id: string; unidadepaiid: string | null; nome: string; ordem: number; }
export interface ProjetoImplantacao { id: string; nome: string; descricao: string | null; progresso: number; etapas: EtapaImplantacao[]; unidades: UnidadeImplantacao[]; exigencias: ExigenciaImplantacao[]; }
export interface ItemTrabalhoImplantacao { projetoId: string; projeto: string; etapa: string; unidade: string | null; atividade: AtividadeImplantacao; }
export interface PlanoImplantacao {
  nome: string; descricao: string; unidades: string[];
  etapas: { nome: string; peso: number; porunidade: boolean; atividades: {
    titulo: string; descricao: string; tipo: TipoAtividade; prioridade: PrioridadeAtividade;
    peso: number; documentoobrigatorio: boolean; exigencias: string[];
  }[] }[];
}

@Injectable({ providedIn: 'root' })
export class ImplantacaoApi {
  readonly revisao = signal(0);
  listar(): Promise<ProjetoImplantacao[]> { return this.request('/api/implantacoes'); }
  obter(id: string): Promise<ProjetoImplantacao> { return this.request(`/api/implantacoes/${id}`); }
  pendencias(): Promise<ItemTrabalhoImplantacao[]> { return this.request('/api/implantacoes/pendencias'); }
  agenda(): Promise<ItemTrabalhoImplantacao[]> { return this.request('/api/implantacoes/agenda'); }
  historico(inicio: string, fim: string, projetoId?: string): Promise<unknown> {
    const parametros = new URLSearchParams({ inicio, fim }); if (projetoId) parametros.set('projetoId', projetoId);
    return this.request(`/api/implantacoes/historico?${parametros}`);
  }
  agendarEtapa(projetoId: string, etapaId: string, dados: { unidadeid: string; titulo: string; descricao: string; tipo: 'VISITA' | 'TREINAMENTO' | 'OUTRA'; dataplanejada: string; horaplanejada: string }): Promise<ProjetoImplantacao> {
    return this.request(`/api/implantacoes/${projetoId}/etapas/${etapaId}/agendamentos`, { method: 'POST', body: JSON.stringify(dados) });
  }
  criarProjeto(nome: string, descricao: string): Promise<ProjetoImplantacao> {
    return this.request('/api/implantacoes', { method: 'POST', body: JSON.stringify({ nome, descricao }) });
  }
  async criarPlano(plano: PlanoImplantacao): Promise<ProjetoImplantacao> {
    const projeto = await this.request<ProjetoImplantacao>('/api/implantacoes/planos', { method: 'POST', body: JSON.stringify(plano) });
    this.revisao.update(valor => valor + 1);
    return projeto;
  }
  criarEtapa(id: string, nome: string, peso: number, porunidade: boolean): Promise<ProjetoImplantacao> {
    return this.request(`/api/implantacoes/${id}/etapas`, { method: 'POST', body: JSON.stringify({ nome, peso, porunidade }) });
  }
  atualizarEtapa(id: string, etapaId: string, nome: string, peso: number): Promise<ProjetoImplantacao> {
    return this.request(`/api/implantacoes/${id}/etapas/${etapaId}`, { method: 'PATCH', body: JSON.stringify({ nome, peso }) });
  }
  criarUnidade(id: string, nome: string, unidadepaiid: string | null): Promise<ProjetoImplantacao> {
    return this.request(`/api/implantacoes/${id}/unidades`, { method: 'POST', body: JSON.stringify({ nome, unidadepaiid }) });
  }
  criarExigencia(projetoId: string, nome: string): Promise<ProjetoImplantacao> {
    return this.request(`/api/implantacoes/${projetoId}/exigencias`, { method: 'POST', body: JSON.stringify({ nome }) });
  }
  renomearExigencia(projetoId: string, exigenciaId: string, nome: string): Promise<ProjetoImplantacao> {
    return this.request(`/api/implantacoes/${projetoId}/exigencias/${exigenciaId}`, { method: 'PATCH', body: JSON.stringify({ nome }) });
  }
  vincularExigencia(projetoId: string, atividadeId: string, exigenciaId: string, todasUnidades: boolean): Promise<ProjetoImplantacao> {
    return this.request(`/api/implantacoes/${projetoId}/atividades/${atividadeId}/exigencias/${exigenciaId}?todasUnidades=${todasUnidades}`, { method: 'POST' });
  }
  desvincularExigencia(projetoId: string, atividadeId: string, exigenciaId: string): Promise<ProjetoImplantacao> {
    return this.request(`/api/implantacoes/${projetoId}/atividades/${atividadeId}/exigencias/${exigenciaId}`, { method: 'DELETE' });
  }
  criarAtividade(projetoId: string, etapaId: string, atividade: Omit<AtividadeImplantacao, 'id' | 'etapaid' | 'estado' | 'ordem' | 'documentos' | 'exigencias'>): Promise<ProjetoImplantacao> {
    return this.request(`/api/implantacoes/${projetoId}/etapas/${etapaId}/atividades`, { method: 'POST', body: JSON.stringify(atividade) });
  }
  atualizarAtividade(projetoId: string, atividade: AtividadeImplantacao, alteracoes: Partial<Pick<AtividadeImplantacao, 'estado' | 'descricao' | 'dataplanejada' | 'datalimite' | 'peso'>>): Promise<ProjetoImplantacao> {
    return this.request(`/api/implantacoes/${projetoId}/atividades/${atividade.id}`, { method: 'PATCH',
      body: JSON.stringify({ estado: atividade.estado, descricao: atividade.descricao, dataplanejada: atividade.dataplanejada, datalimite: atividade.datalimite, ...alteracoes }) });
  }
  async anexar(projetoId: string, atividadeId: string, arquivo: File, exigenciaId?: string): Promise<void> {
    const dados = new FormData(); dados.set('arquivo', arquivo);
    if (exigenciaId) dados.set('exigenciaid', exigenciaId);
    await this.request(`/api/implantacoes/${projetoId}/atividades/${atividadeId}/documentos`, { method: 'POST', body: dados });
  }
  async anexarMarco(projetoId: string, marcoId: string, arquivo: File): Promise<void> {
    const dados = new FormData(); dados.set('arquivo', arquivo);
    await this.request(`/api/implantacoes/${projetoId}/marcos/${marcoId}/documentos`, { method: 'POST', body: dados });
  }
  urlDocumento(id: string): string { return `/api/implantacoes/documentos/${encodeURIComponent(id)}`; }

  private async request<T>(url: string, init: RequestInit = {}): Promise<T> {
    const headers = new Headers(init.headers);
    if (init.body && !(init.body instanceof FormData)) headers.set('Content-Type', 'application/json');
    const resposta = await fetch(url, { ...init, headers, credentials: 'same-origin' });
    if (!resposta.ok) {
      const erro = await resposta.json().catch(() => null);
      throw new Error(erro?.message ?? 'Não foi possível concluir a operação.');
    }
    return resposta.json() as Promise<T>;
  }
}
