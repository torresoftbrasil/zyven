import { Component, OnInit, computed, effect, signal } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { ZyvenDate } from '../shared/zyven-date/zyven-date';
import { ZyvenSelect, ZyvenOption } from '../shared/zyven-select/zyven-select';
import { ImplantacaoApi, ItemTrabalhoImplantacao } from './implantacao-api';
import { CelulaMatriz, EtapaMatriz, ImplantacaoMatrizApi, MarcoMatriz, ModuloMatriz, ProjetoMatriz, TarefaMatriz, UnidadeMatriz } from './implantacao-matriz-api';

type Selecao = { etapaId: string; unidadeId: string | null };
type Editor = 'projeto' | 'modulo' | 'renomear-modulo' | 'unidade' | 'etapa' | 'marco' | null;

@Component({
  selector: 'app-implantacoes',
  standalone: true,
  imports: [NgTemplateOutlet, ZyvenDate, ZyvenSelect],
  templateUrl: './implantacoes.html',
  styleUrls: ['./implantacoes.css', './implantacoes-transitions.css', './implantacoes-matriz.css', './implantacoes-polish.css', './implantacoes-responsive.css', './implantacoes-unidades.css', './implantacoes-anexos.css'],
})
export class Implantacoes implements OnInit {
  readonly opcoesAgendamento: ZyvenOption[] = [{ value: 'VISITA', label: 'Visita' }, { value: 'TREINAMENTO', label: 'Treinamento' }, { value: 'OUTRA', label: 'Outro compromisso' }];
  readonly opcoesHorario: ZyvenOption[] = Array.from({ length: 56 }, (_, indice) => { const hora = String(Math.floor(indice / 4) + 7).padStart(2, '0'); const minuto = String((indice % 4) * 15).padStart(2, '0'); return { value: `${hora}:${minuto}`, label: `${hora}:${minuto}` }; });
  readonly projetos = signal<ProjetoMatriz[]>([]);
  readonly projetoId = signal<string | null>(null);
  readonly moduloId = signal<string | null>(null);
  readonly selecao = signal<Selecao | null>(null);
  readonly editor = signal<Editor>(null);
  readonly menuUnidadeId = signal<string | null>(null);
  readonly editorUnidadeId = signal<string | null>(null);
  readonly unidadeParaExcluir = signal<UnidadeMatriz | null>(null);
  readonly editorTarefa = signal<string | null>(null);
  readonly todasFrentesNovaTarefa = signal(false);
  readonly menuTarefaId = signal<string | null>(null);
  readonly menuAnexoId = signal<string | null>(null);
  readonly agendamentoAberto = signal(false);
  readonly agendamentoTipo = signal<'VISITA' | 'TREINAMENTO' | 'OUTRA'>('VISITA');
  readonly agendamentoData = signal('');
  readonly agendamentoHora = signal('09:00');
  readonly exclusao = signal<{ tipo: 'etapa' | 'marco'; id: string; nome: string } | null>(null);
  readonly carregando = signal(true);
  readonly operando = signal(false);
  readonly erro = signal('');
  readonly aviso = signal('');
  readonly pendencias = signal<ItemTrabalhoImplantacao[]>([]);
  readonly compromissos = signal<ItemTrabalhoImplantacao[]>([]);
  readonly documentoAberto = signal<{ nome: string; url: SafeResourceUrl } | null>(null);
  readonly scannerMarco = signal<MarcoMatriz | null>(null);
  readonly projeto = computed(() => this.projetos().find(p => p.id === this.projetoId()) ?? this.projetos()[0] ?? null);
  readonly modulo = computed(() => this.projeto()?.modulos.find(m => m.id === this.moduloId()) ?? this.projeto()?.modulos[0] ?? null);
  readonly etapa = computed(() => this.modulo()?.etapas.find(e => e.id === this.selecao()?.etapaId) ?? null);
  readonly unidade = computed(() => this.projeto()?.unidades.find(u => u.id === this.selecao()?.unidadeId) ?? null);
  readonly celula = computed(() => this.etapa()?.celulas.find(c => c.unidadeid === this.selecao()?.unidadeId) ?? null);

  constructor(private readonly matriz: ImplantacaoMatrizApi, private readonly api: ImplantacaoApi,
              private readonly sanitizer: DomSanitizer) {
    effect(() => { if (this.api.revisao() > 0) void this.recarregar(); });
  }

  ngOnInit(): void { void this.recarregar(); }

  async recarregar(): Promise<void> {
    const primeiraCarga = this.projetos().length === 0;
    if (primeiraCarga) this.carregando.set(true);
    try {
      const [projetos, pendencias, compromissos] = await Promise.all([this.matriz.listar(), this.api.pendencias(), this.api.agenda()]);
      this.projetos.set(projetos);
      this.pendencias.set(pendencias);
      this.compromissos.set(compromissos);
      if (!projetos.some(p => p.id === this.projetoId())) this.projetoId.set(projetos[0]?.id ?? null);
      if (!this.projeto()?.modulos.some(m => m.id === this.moduloId())) this.moduloId.set(this.projeto()?.modulos[0]?.id ?? null);
      this.erro.set('');
    } catch (erro) { this.erro.set(this.mensagem(erro)); }
    finally { if (primeiraCarga) this.carregando.set(false); }
  }

  selecionarProjeto(projeto: ProjetoMatriz): void {
    this.projetoId.set(projeto.id); this.moduloId.set(projeto.modulos[0]?.id ?? null); this.selecao.set(null); this.editor.set(null);
    this.menuUnidadeId.set(null); this.editorUnidadeId.set(null); this.unidadeParaExcluir.set(null);
  }
  selecionarModulo(modulo: ModuloMatriz): void { this.moduloId.set(modulo.id); this.selecao.set(null); this.editor.set(null); }
  abrirCelula(etapa: EtapaMatriz, unidade: UnidadeMatriz): void { this.selecao.set({ etapaId: etapa.id, unidadeId: unidade.id }); this.todasFrentesNovaTarefa.set(false); this.editor.set(null); }
  configurarEtapa(etapa: EtapaMatriz): void { this.selecao.set({ etapaId: etapa.id, unidadeId: null }); this.todasFrentesNovaTarefa.set(false); this.editor.set(null); }
  fecharGaveta(): void { this.selecao.set(null); this.editorTarefa.set(null); this.todasFrentesNovaTarefa.set(false); this.scannerMarco.set(null); this.agendamentoAberto.set(false); }
  fecharDocumento(): void { this.documentoAberto.set(null); }
  abrirScanner(marco: MarcoMatriz): void {
    this.erro.set(''); this.scannerMarco.set(marco);
    requestAnimationFrame(() => document.querySelector<HTMLButtonElement>('app-document-scanner button[aria-label="Fechar scanner"]')?.focus());
  }
  fecharScanner(): void { this.scannerMarco.set(null); this.erro.set(''); }

  iniciarEditor(editor: Editor): void {
    this.editorUnidadeId.set(null); this.menuUnidadeId.set(null);
    this.editor.set(editor);
    requestAnimationFrame(() => [...document.querySelectorAll<HTMLInputElement>('.impl-inline-input')].find(campo => campo.getClientRects().length > 0)?.focus());
  }
  cancelarEditor(): void { this.editor.set(null); }
  alternarMenuUnidade(unidadeId: string): void {
    this.menuUnidadeId.update(atual => atual === unidadeId ? null : unidadeId);
  }
  iniciarEdicaoUnidade(unidade: UnidadeMatriz): void {
    this.menuUnidadeId.set(null); this.editor.set(null); this.editorUnidadeId.set(unidade.id);
    requestAnimationFrame(() => [...document.querySelectorAll<HTMLInputElement>('.impl-unit-edit')].find(campo => campo.getClientRects().length > 0)?.focus());
  }
  salvarNomeUnidade(evento: Event, unidade: UnidadeMatriz): void {
    evento.preventDefault();
    if (this.operando() || this.editorUnidadeId() !== unidade.id) return;
    const nome = (evento.target as HTMLInputElement).value.trim();
    if (!nome || nome === unidade.nome) { this.editorUnidadeId.set(null); return; }
    const projeto = this.projeto(); if (!projeto) return;
    void this.executar(() => this.matriz.renomearUnidade(projeto.id, unidade.id, nome), 'Frente renomeada.', () => this.editorUnidadeId.set(null));
  }
  cancelarEdicaoUnidade(evento: KeyboardEvent): void {
    if (evento.key === 'Escape') { evento.preventDefault(); evento.stopPropagation(); this.editorUnidadeId.set(null); }
  }
  pedirExclusaoUnidade(unidade: UnidadeMatriz): void {
    this.menuUnidadeId.set(null); this.unidadeParaExcluir.set(unidade);
    requestAnimationFrame(() => document.querySelector<HTMLButtonElement>('.impl-unit-confirm-cancel')?.focus());
  }
  cancelarExclusaoUnidade(): void { this.unidadeParaExcluir.set(null); this.erro.set(''); }
  confirmarExclusaoUnidade(): void {
    const unidade = this.unidadeParaExcluir(); const projeto = this.projeto();
    if (!unidade || !projeto) return;
    void this.executar(() => this.matriz.excluirUnidade(projeto.id, unidade.id), 'Frente excluída.', () => {
      if (this.selecao()?.unidadeId === unidade.id) this.fecharGaveta();
      this.unidadeParaExcluir.set(null);
    });
  }
  cancelarSeVazio(evento: KeyboardEvent): void {
    if (evento.key === 'Escape' || (evento.key === 'Backspace' && !(evento.target as HTMLInputElement).value)) {
      evento.preventDefault(); this.cancelarEditor(); this.editorTarefa.set(null);
    }
  }
  criarInline(evento: Event, tipo: Exclude<Editor, null>): void {
    evento.preventDefault();
    const campo = evento.target as HTMLInputElement;
    const nome = campo.value.trim(); if (!nome || this.operando()) return;
    const projeto = this.projeto(); const modulo = this.modulo(); const etapa = this.etapa();
    if (tipo === 'projeto') {
      void this.executar(async () => {
        const criado = await this.api.criarProjeto(nome, '');
        const todos = await this.matriz.listar();
        this.projetos.set(todos); this.projetoId.set(criado.id); this.moduloId.set(null);
      }, 'Projeto criado.', () => this.editor.set(null));
      return;
    }
    if (!projeto) return;
    if (tipo === 'renomear-modulo' && modulo) {
      void this.executar(() => this.matriz.renomearModulo(projeto.id, modulo.id, nome), 'Módulo renomeado.', () => this.editor.set(null));
      return;
    }
    const acao = tipo === 'modulo' ? this.matriz.criarModulo(projeto.id, nome)
      : tipo === 'unidade' ? this.matriz.criarUnidade(projeto.id, nome)
      : tipo === 'etapa' && modulo ? this.matriz.criarEtapa(projeto.id, modulo.id, nome)
      : tipo === 'marco' && etapa ? this.matriz.criarMarco(projeto.id, etapa.id, this.selecao()?.unidadeId ?? null, nome, false)
      : null;
    if (!acao) return;
    void this.executar(() => acao, 'Adicionado.', () => {
      if (tipo === 'modulo') this.moduloId.set(this.projeto()?.modulos.at(-1)?.id ?? null);
      if (evento.type === 'keydown' && (tipo === 'unidade' || tipo === 'etapa' || tipo === 'marco')) {
        campo.value = '';
        requestAnimationFrame(() => campo.focus());
      } else this.editor.set(null);
    });
  }

  criarTarefa(evento: Event, marco: MarcoMatriz | null): void {
    evento.preventDefault();
    const campo = evento.target as HTMLInputElement;
    const titulo = campo.value.trim(); const projeto = this.projeto(); const etapa = this.etapa();
    if (!titulo || !projeto || !etapa || this.operando()) return;
    const unidadeId = this.selecao()?.unidadeId ?? null;
    const todas = unidadeId !== null && marco === null && this.todasFrentesNovaTarefa();
    void this.executar(() => todas
      ? this.matriz.criarTarefaTodasFrentes(projeto.id, etapa.id, titulo)
      : this.matriz.criarTarefa(projeto.id, etapa.id, unidadeId, marco?.id ?? null, titulo),
      todas ? 'Tarefa criada nas frentes aplicáveis.' : 'Tarefa criada.', () => { campo.value = ''; campo.focus(); });
  }

  atualizarEtapa(campo: 'nome' | 'peso', valor: string): void {
    const projeto = this.projeto(); const etapa = this.etapa(); if (!projeto || !etapa) return;
    const nome = campo === 'nome' ? valor.trim() : etapa.nome;
    const peso = campo === 'peso' ? Number(valor) : etapa.peso;
    if (!nome || peso < 0 || peso > 100 || (nome === etapa.nome && peso === etapa.peso)) return;
    if (campo === 'peso' && peso > this.impactoDisponivel(etapa)) { this.erro.set(`Restam ${this.impactoDisponivel(etapa)}% para alocar.`); return; }
    void this.executar(() => this.matriz.atualizarEtapa(projeto.id, etapa.id, nome, peso), 'Etapa atualizada.');
  }
  configurarTodasFrentes(etapa: EtapaMatriz): void {
    const projeto = this.projeto(); if (!projeto) return;
    const todas = !etapa.valetodasfrentes;
    void this.executar(() => this.matriz.configurarAplicacao(projeto.id, etapa.id, todas,
      todas ? [] : projeto.unidades.map(u => u.id)), todas ? 'Etapa liberada para todas as frentes.' : 'Selecione as frentes da etapa.');
  }
  alternarFrente(etapa: EtapaMatriz, frente: UnidadeMatriz): void {
    const projeto = this.projeto(); if (!projeto) return;
    const selecionadas = etapa.frentesaplicadas.includes(frente.id)
      ? etapa.frentesaplicadas.filter(id => id !== frente.id) : [...etapa.frentesaplicadas, frente.id];
    if (!selecionadas.length) { this.erro.set('A etapa precisa valer para ao menos uma frente.'); return; }
    void this.executar(() => this.matriz.configurarAplicacao(projeto.id, etapa.id, false, selecionadas), 'Frentes da etapa atualizadas.');
  }
  impactoAlocado(): number { return this.projeto()?.modulos.flatMap(m => m.etapas).reduce((soma, etapa) => soma + Number(etapa.peso), 0) ?? 0; }
  impactoDisponivel(etapa: EtapaMatriz): number { return Math.max(0, 100 - this.impactoAlocado() + Number(etapa.peso)); }
  atualizarCelula(campo: 'datainicio' | 'prazo' | 'notas', valor: string): void {
    const projeto = this.projeto(); const etapa = this.etapa(); const celula = this.celula();
    if (!projeto || !etapa || !celula) return;
    const alteracoes = { datainicio: celula.datainicio, prazo: celula.prazo, peso: celula.peso, notas: celula.notas };
    if (campo === 'datainicio') alteracoes.datainicio = valor || null;
    if (campo === 'prazo') alteracoes.prazo = valor || null;
    if (campo === 'notas') alteracoes.notas = valor.trim();
    if (Object.is(alteracoes[campo], celula[campo])) return;
    void this.executar(() => this.matriz.atualizarCelula(projeto.id, etapa.id, celula.unidadeid, alteracoes), 'Atualizado.');
  }
  marcarTarefa(tarefa: TarefaMatriz, concluida: boolean): void {
    const projeto = this.projeto(); if (!projeto || tarefa.estado === 'MODELO') return;
    void this.executar(() => this.matriz.atualizarTarefa(projeto.id, tarefa.id, concluida ? 'CONCLUIDA' : 'PENDENTE'), 'Tarefa atualizada.');
  }
  definirImpeditiva(tarefa: TarefaMatriz): void {
    const projeto = this.projeto(); if (!projeto || tarefa.estado === 'MODELO') return;
    this.menuTarefaId.set(null);
    void this.executar(() => this.matriz.definirImpeditiva(projeto.id, tarefa.id, !tarefa.impeditiva), tarefa.impeditiva ? 'Impedimento removido.' : 'Tarefa marcada como impeditiva.');
  }
  rotuloEstado(estado: string): string { return ({ PENDENTE: 'Pendente', EM_ANDAMENTO: 'Em andamento', BLOQUEADA: 'Bloqueada', CONCLUIDA: 'Concluída' } as Record<string, string>)[estado] ?? estado; }
  agendamentos(celula: CelulaMatriz): TarefaMatriz[] { return celula.tarefas.filter(t => !!t.dataplanejada && !!t.horaplanejada); }
  tarefasAvulsas(celula: CelulaMatriz): TarefaMatriz[] { return celula.tarefas.filter(t => !t.horaplanejada); }
  salvarAgendamento(evento: Event): void {
    evento.preventDefault(); const formulario = evento.target as HTMLFormElement;
    const titulo = (formulario.elements.namedItem('titulo') as HTMLInputElement).value.trim();
    const descricao = (formulario.elements.namedItem('descricao') as HTMLTextAreaElement).value.trim();
    const projeto = this.projeto(); const etapa = this.etapa(); const unidade = this.unidade();
    if (!titulo || !this.agendamentoData() || !this.agendamentoHora() || !projeto || !etapa || !unidade) return;
    void this.executar(async () => { await this.api.agendarEtapa(projeto.id, etapa.id, { unidadeid: unidade.id, titulo, descricao, tipo: this.agendamentoTipo(), dataplanejada: this.agendamentoData(), horaplanejada: this.agendamentoHora() }); return this.matriz.obter(projeto.id); }, 'Agendamento incluído na Agenda.', () => this.agendamentoAberto.set(false));
  }
  pedirExclusao(tipo: 'etapa' | 'marco', id: string, nome: string): void { this.exclusao.set({ tipo, id, nome }); }
  confirmarExclusao(): void {
    const alvo = this.exclusao(); const projeto = this.projeto(); if (!alvo || !projeto) return;
    void this.executar(() => alvo.tipo === 'etapa' ? this.matriz.excluirEtapa(projeto.id, alvo.id) : this.matriz.excluirMarco(projeto.id, alvo.id),
      alvo.tipo === 'etapa' ? 'Etapa excluída.' : 'Subetapa excluída.', () => { if (alvo.tipo === 'etapa') this.fecharGaveta(); this.exclusao.set(null); });
  }
  marcarMarco(marco: MarcoMatriz, concluido: boolean): void {
    const projeto = this.projeto(); if (!projeto || marco.total > 0) return;
    void this.executar(() => this.matriz.concluirMarco(projeto.id, marco.id, concluido), 'Marco atualizado.');
  }
  definirPadrao(marco: MarcoMatriz, padrao: boolean): void {
    const projeto = this.projeto(); if (!projeto) return;
    void this.executar(() => this.matriz.definirPadrao(projeto.id, marco.id, padrao), 'Modelo atualizado.');
  }
  excluirTarefa(tarefa: TarefaMatriz): void {
    const projeto = this.projeto(); if (!projeto) return;
    void this.executar(() => this.matriz.excluirTarefa(projeto.id, tarefa.id), 'Tarefa removida.');
  }
  anexar(evento: Event, tarefa: TarefaMatriz): void {
    const campo = evento.target as HTMLInputElement; const arquivo = campo.files?.[0]; const projeto = this.projeto();
    if (!arquivo || !projeto) return;
    if (!['application/pdf', 'image/png', 'image/jpeg', 'image/webp', 'text/plain'].includes(arquivo.type) || arquivo.size > 10_000_000) {
      this.erro.set('Escolha PDF, imagem ou texto de até 10 MB.'); campo.value = ''; return;
    }
    void this.executar(async () => { await this.api.anexar(projeto.id, tarefa.id, arquivo); return this.matriz.listar().then(todos => {
      this.projetos.set(todos); return undefined;
    }); }, 'Evidência anexada.');
    campo.value = '';
  }
  anexarMarco(evento: Event, marco: MarcoMatriz): void {
    const campo = evento.target as HTMLInputElement;
    const arquivo = campo.files?.[0];
    campo.value = '';
    if (arquivo) this.anexarArquivoMarco(arquivo, marco);
  }
  anexarDigitalizacao(arquivo: File): void {
    const marco = this.scannerMarco();
    if (marco) this.anexarArquivoMarco(arquivo, marco, true);
  }
  private anexarArquivoMarco(arquivo: File, marco: MarcoMatriz, fecharScanner = false): void {
    const projeto = this.projeto();
    if (!projeto || this.operando()) return;
    const tipos = ['application/pdf', 'image/png', 'image/jpeg', 'image/webp', 'image/heic', 'image/heif', 'text/plain',
      'application/msword', 'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
      'application/vnd.oasis.opendocument.text'];
    if (!tipos.includes(arquivo.type) || arquivo.size === 0 || arquivo.size > 10_000_000) {
      this.erro.set('Escolha PDF, DOC, DOCX, ODT, imagem ou texto de até 10 MB.'); return;
    }
    void this.executar(async () => {
      await this.api.anexarMarco(projeto.id, marco.id, arquivo);
      this.projetos.set(await this.matriz.listar());
    }, 'Anexo salvo na subetapa.', fecharScanner ? () => this.fecharScanner() : undefined);
  }
  documentoVisualizavel(tipo: string): boolean {
    return ['application/pdf', 'image/png', 'image/jpeg', 'image/webp', 'text/plain'].includes(tipo);
  }
  urlDocumento(id: string): string { return this.api.urlDocumento(id); }
  abrirDocumento(id: string, nome: string): void {
    if (!/^[a-f0-9-]{36}$/i.test(id)) return;
    this.documentoAberto.set({ nome, url: this.sanitizer.bypassSecurityTrustResourceUrl(this.api.urlDocumento(id)) });
  }

  celulaDaEtapa(etapa: EtapaMatriz, unidade: UnidadeMatriz): CelulaMatriz | null {
    return etapa.celulas.find(item => item.unidadeid === unidade.id) ?? null;
  }
  etapasAplicaveis(unidade: UnidadeMatriz, modulo: ModuloMatriz): number {
    return modulo.etapas.filter(etapa => this.celulaDaEtapa(etapa, unidade)?.estado !== 'NAO_APLICA').length;
  }
  etapasConcluidas(unidade: UnidadeMatriz, modulo: ModuloMatriz): number {
    return modulo.etapas.filter(etapa => {
      const celula = this.celulaDaEtapa(etapa, unidade);
      return celula?.estado !== 'NAO_APLICA' && celula?.progresso === 100;
    }).length;
  }
  etiqueta(celula: CelulaMatriz | null): string {
    if (celula?.estado === 'NAO_APLICA') return 'Fora do escopo';
    if (!celula || !celula.total) return 'A definir';
    return `${celula.concluidas}/${celula.total} ${celula.progresso === 100 ? 'Concluído' : celula.estado === 'BLOQUEADA' ? 'Bloqueado' : celula.concluidas ? 'Em andamento' : 'Pendente'}`;
  }
  private async executar(acao: () => Promise<ProjetoMatriz | void>, mensagem: string, sucesso?: () => void): Promise<void> {
    if (this.operando()) return;
    this.operando.set(true); this.erro.set(''); this.aviso.set('');
    try {
      const atualizado = await acao();
      if (atualizado) this.projetos.update(atuais => atuais.map(item => item.id === atualizado.id ? atualizado : item));
      const [pendencias, compromissos] = await Promise.all([this.api.pendencias(), this.api.agenda()]);
      this.pendencias.set(pendencias); this.compromissos.set(compromissos);
      sucesso?.(); this.aviso.set(mensagem);
      this.api.revisao.update(valor => valor + 1);
    } catch (erro) { this.erro.set(this.mensagem(erro)); }
    finally { this.operando.set(false); }
  }
  private mensagem(erro: unknown): string { return erro instanceof Error ? erro.message : 'Não foi possível concluir a operação.'; }
}
