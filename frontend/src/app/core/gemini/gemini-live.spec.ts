import { HttpClient } from '@angular/common/http';
import { LiveServerMessage } from '@google/genai';
import { ZyvenAudioState } from '../audio/zyven-audio-state';
import { GeminiLive } from './gemini-live';
import { ImplantacaoApi } from '../../implantacao/implantacao-api';
import { vi } from 'vitest';

describe('GeminiLive', () => {
  it('exige confirmação nova antes de gravar um plano de implantação', async () => {
    const criarPlano = vi.fn().mockResolvedValue({ nome: 'Assistência Social', etapas: [{}], unidades: [{}] });
    const live = new GeminiLive({} as HttpClient, new ZyvenAudioState(), { criarPlano } as unknown as ImplantacaoApi);
    live.definirAcoesFinanceiras({} as Parameters<GeminiLive['definirAcoesFinanceiras']>[0]);
    const responder = vi.fn();
    live['session'] = { sendToolResponse: responder } as unknown as NonNullable<GeminiLive['session']>;
    const plano = { nome: 'Assistência Social', unidades: ['CRAS 1'], etapas: [
      { nome: 'Importação', peso: 50, porunidade: false, atividades: [{ titulo: 'Validar pessoas', tipo: 'VALIDACAO', prioridade: 'MEDIA', peso: 1, documentoobrigatorio: false }] },
    ] };
    live['handleMessage']({ toolCall: { functionCalls: [{ id: 'previa', name: 'proporPlanoImplantacao', args: plano }] } } as unknown as LiveServerMessage);
    await vi.waitFor(() => expect(responder).toHaveBeenCalledTimes(1));
    expect(criarPlano).not.toHaveBeenCalled();
    live['handleMessage']({ toolCall: { functionCalls: [{ id: 'cedo', name: 'confirmarPlanoImplantacao', args: {} }] } } as LiveServerMessage);
    await vi.waitFor(() => expect(responder).toHaveBeenCalledTimes(2));
    expect(responder.mock.calls[1][0].functionResponses[0].response.error).toContain('confirmação explícita');
    expect(criarPlano).not.toHaveBeenCalled();
    live['registrarRespostaPlano']('Sim, pode criar');
    live['handleMessage']({ toolCall: { functionCalls: [{ id: 'confirmado', name: 'confirmarPlanoImplantacao', args: {} }] } } as LiveServerMessage);
    await vi.waitFor(() => expect(criarPlano).toHaveBeenCalledOnce());
  });
  it('pede o microfone e cumprimenta somente depois da autorização', async () => {
    const live = new GeminiLive({} as HttpClient, new ZyvenAudioState());
    const enviar = vi.fn();
    live['session'] = { sendClientContent: enviar } as unknown as NonNullable<GeminiLive['session']>;
    live['cumprimentoPendente'] = true;
    let autorizar!: () => void;
    const permissao = new Promise<void>(resolve => { autorizar = resolve; });
    const abrirMicrofone = vi.spyOn(live as unknown as { startMicrophone: () => Promise<void> }, 'startMicrophone').mockReturnValue(permissao);

    live['handleMessage']({ setupComplete: true } as unknown as LiveServerMessage);
    expect(abrirMicrofone).toHaveBeenCalledOnce();
    expect(enviar).not.toHaveBeenCalled();
    autorizar();
    await vi.waitFor(() => expect(enviar).toHaveBeenCalledOnce());
    expect(enviar.mock.calls[0][0].turns[0].parts[0].text).toContain('Estou aqui, senhor.');
  });

  it('encerra a sessão quando o microfone é negado para permitir nova tentativa', async () => {
    const audioState = new ZyvenAudioState();
    const live = new GeminiLive({} as HttpClient, audioState);
    const fechar = vi.fn();
    live['session'] = { close: fechar } as unknown as NonNullable<GeminiLive['session']>;
    vi.spyOn(live as unknown as { startMicrophone: () => Promise<void> }, 'startMicrophone')
      .mockRejectedValue(new DOMException('Permissão negada', 'NotAllowedError'));

    live['handleMessage']({ setupComplete: true } as unknown as LiveServerMessage);
    await vi.waitFor(() => expect(audioState.status()).toBe('MICROFONE INDISPONÍVEL'));
    expect(fechar).toHaveBeenCalledOnce();
    expect(live.emConversa()).toBe(false);
    expect(live.erro()).toContain('Permita o acesso ao microfone');
  });

  it('consulta os dados atuais antes de responder ao bom dia', async () => {
    const get = vi.fn().mockReturnValue({ toPromise: async () => ({
      tarefaspendentes: [{ titulo: 'Pagar aluguel', status: 'PENDENTE', prioridade: 'ALTA', dataplanejada: null, datalimite: '2026-12-03' }],
      demandassugeridas: [],
    }) });
    const live = new GeminiLive({ get } as unknown as HttpClient, new ZyvenAudioState());
    live['conversaId'] = 'conversa-teste';
    const preparar = vi.fn().mockResolvedValue('AVISOS PENDENTES (1): TREINO: Treinar hoje.');
    live.definirResumoMatinal(preparar);
    const responder = vi.fn();
    live['session'] = { sendToolResponse: responder } as unknown as NonNullable<GeminiLive['session']>;
    live.aquecerResumoMatinal();

    live['handleMessage']({ toolCall: { functionCalls: [{ id: 'manha', name: 'prepararResumoDoDia', args: {} }] } } as LiveServerMessage);
    await vi.waitFor(() => expect(responder).toHaveBeenCalledOnce());
    const retorno = responder.mock.calls[0][0].functionResponses[0].response.output as string;
    expect(get).toHaveBeenCalledWith('/api/conversas/conversa-teste/contexto');
    expect(preparar).toHaveBeenCalledOnce();
    expect(retorno).toContain('Pagar aluguel');
    expect(retorno).toContain('Treinar hoje');
    live['handleMessage']({ toolCall: { functionCalls: [{ id: 'tarde', name: 'prepararResumoDoDia', args: {} }] } } as LiveServerMessage);
    await vi.waitFor(() => expect(responder).toHaveBeenCalledTimes(2));
    expect(preparar).toHaveBeenCalledOnce();
  });

  it('aguarda Zyven sem abrir sessão Live e retoma após a chamada', async () => {
    const audioState = new ZyvenAudioState();
    const criarSessao = vi.fn();
    const live = new GeminiLive({ post: criarSessao } as unknown as HttpClient, audioState);
    let reconhecimento!: { onresult: ((evento: unknown) => void) | null; onend: (() => void) | null; onerror: ((evento: { error: string }) => void) | null; start: ReturnType<typeof vi.fn>; stop: ReturnType<typeof vi.fn> };
    class ReconhecimentoFake {
      lang = ''; continuous = false; interimResults = false;
      onresult: ((evento: unknown) => void) | null = null;
      onend: (() => void) | null = null;
      onerror: ((evento: { error: string }) => void) | null = null;
      start = vi.fn(); stop = vi.fn();
      constructor() { reconhecimento = this; }
    }
    Object.defineProperty(window, 'SpeechRecognition', { configurable: true, value: ReconhecimentoFake });
    try {
      await live.aguardarChamada();
      expect(audioState.armed()).toBe(true);
      expect(audioState.status()).toBe('AGUARDANDO ZYVEN');
      expect(criarSessao).not.toHaveBeenCalled();
      const conectar = vi.spyOn(live, 'connect').mockResolvedValue();
      reconhecimento.onresult?.({ resultIndex: 0, results: [{ isFinal: true, 0: { transcript: 'Zyven, abra minhas tarefas' } }] });
      expect(conectar).toHaveBeenCalledWith('VOZ');
      expect(reconhecimento.stop).toHaveBeenCalledOnce();
    } finally {
      await live.disconnect();
      Reflect.deleteProperty(window, 'SpeechRecognition');
    }
  });

  it('pausa a sessão ao ouvir uma frase de encerramento', () => {
    const live = new GeminiLive({} as HttpClient, new ZyvenAudioState());
    expect(live['comandoDePausa']('Por hoje é só.')).toBe(true);
    expect(live['comandoDePausa']('Só isso, Zyven!')).toBe(true);
    expect(live['comandoDePausa']('Somente Zyve')).toBe(true);
    expect(live['comandoDePausa']('Zyven, nada por enquanto')).toBe(true);
    expect(live['comandoDePausa']('Só quero ver minhas tarefas')).toBe(false);
    const aguardar = vi.spyOn(live, 'aguardarChamada').mockResolvedValue();
    live['handleMessage']({ serverContent: { inputTranscription: { text: 'Por hoje é só.', finished: true } } } as unknown as LiveServerMessage);
    expect(aguardar).toHaveBeenCalledOnce();
  });

  it('encaminha a prévia mesmo quando a ferramenta chega antes da transcrição', async () => {
    const live = new GeminiLive({} as HttpClient, new ZyvenAudioState());
    const preparar = vi.fn().mockResolvedValue('Prévia pronta. Posso importar?');
    live.definirAcoesFinanceiras({ prepararImportacao: preparar, confirmarImportacao: () => '', abrirRevisao: async () => '', consultarLancamentos: async () => '', renomearSelecionados: async () => '', categorizarSelecionados: async () => '', confirmarSelecionados: async () => '', aplicarRegra: async () => '', cancelarImportacao: () => '', prepararTreinos: async () => '', confirmarTreinos: async () => '', moverTreino: async () => '' });

    live['handleMessage']({ toolCall: { functionCalls: [{ id: 'importar', name: 'solicitarImportacaoOfx', args: {} }] } } as LiveServerMessage);
    await Promise.resolve();

    expect(preparar).toHaveBeenCalledOnce();
  });

  it('impede confirmar o OFX no mesmo turno da prévia', async () => {
    const live = new GeminiLive({} as HttpClient, new ZyvenAudioState());
    const confirmar = vi.fn().mockReturnValue('Importação iniciada');
    const enviar = vi.fn();
    live.definirAcoesFinanceiras({ prepararImportacao: async () => 'Posso importar?', confirmarImportacao: confirmar, abrirRevisao: async () => '', consultarLancamentos: async () => '', renomearSelecionados: async () => '', categorizarSelecionados: async () => '', confirmarSelecionados: async () => '', aplicarRegra: async () => '', cancelarImportacao: () => '', prepararTreinos: async () => '', confirmarTreinos: async () => '', moverTreino: async () => '' });
    live['session'] = { sendToolResponse: enviar } as unknown as NonNullable<GeminiLive['session']>;
    live['handleMessage']({ toolCall: { functionCalls: [{ id: 'previa', name: 'solicitarImportacaoOfx', args: {} }] } } as LiveServerMessage);
    await new Promise(resolve => setTimeout(resolve, 0));
    live['handleMessage']({ toolCall: { functionCalls: [{ id: 'cedo', name: 'confirmarImportacaoOfx', args: {} }] } } as LiveServerMessage);
    await new Promise(resolve => setTimeout(resolve, 0));
    expect(confirmar).not.toHaveBeenCalled();
    live['handleMessage']({ serverContent: { turnComplete: true } } as LiveServerMessage);
    live['handleMessage']({ toolCall: { functionCalls: [{ id: 'agora', name: 'confirmarImportacaoOfx', args: {} }] } } as LiveServerMessage);
    await new Promise(resolve => setTimeout(resolve, 0));
    expect(confirmar).toHaveBeenCalledOnce();
  });

  it('consulta lançamentos processados durante a revisão', async () => {
    const live = new GeminiLive({} as HttpClient, new ZyvenAudioState());
    const consultar = vi.fn().mockResolvedValue('3 lançamentos salvos com UBER.');
    const enviar = vi.fn();
    live.definirAcoesFinanceiras({ prepararImportacao: async () => '', confirmarImportacao: () => '', abrirRevisao: async () => '', consultarLancamentos: consultar, renomearSelecionados: async () => '', categorizarSelecionados: async () => '', confirmarSelecionados: async () => '', aplicarRegra: async () => '', cancelarImportacao: () => '', prepararTreinos: async () => '', confirmarTreinos: async () => '', moverTreino: async () => '' });
    live['session'] = { sendToolResponse: enviar } as unknown as NonNullable<GeminiLive['session']>;
    live['handleMessage']({ toolCall: { functionCalls: [{ id: 'consulta', name: 'consultarLancamentosFinanceiros', args: { termo: 'uber', pagina: 0 } }] } } as unknown as LiveServerMessage);
    await new Promise(resolve => setTimeout(resolve, 0));
    expect(consultar).toHaveBeenCalledWith('uber', 0);
    expect(enviar).toHaveBeenCalledWith({ functionResponses: [{ id: 'consulta', name: 'consultarLancamentosFinanceiros', response: { output: '3 lançamentos salvos com UBER.' } }] });
  });
});
