import { AfterViewInit, ChangeDetectionStrategy, Component, ElementRef, OnDestroy, ViewChild, input, output, signal } from '@angular/core';
import type { Quad } from '@quannqit/doc-scanner';

interface PaginaDigitalizada {
  id: number;
  imagem: Blob;
  previa: string;
}

@Component({
  selector: 'app-document-scanner',
  standalone: true,
  templateUrl: './document-scanner.html',
  styleUrl: './document-scanner.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DocumentScannerComponent implements AfterViewInit, OnDestroy {
  @ViewChild('video') private video?: ElementRef<HTMLVideoElement>;
  @ViewChild('visor') private visor?: ElementRef<HTMLCanvasElement>;

  readonly pdfGerado = output<File>();
  readonly cancelado = output<void>();
  readonly telaCheia = input(false);
  readonly autoiniciar = input(false);
  readonly paginas = signal<PaginaDigitalizada[]>([]);
  readonly cameraAtiva = signal(false);
  readonly processando = signal(false);
  readonly mensagem = signal('Aponte a câmera para uma folha ou escolha fotos.');
  readonly revisando = signal(false);
  readonly pontos = signal<Quad | null>(null);
  readonly origemDimensoes = signal({ largura: 1, altura: 1 });
  readonly previaOrigem = signal('');

  private stream: MediaStream | null = null;
  private origem: HTMLCanvasElement | null = null;
  private filaFotos: File[] = [];
  private temporizador: ReturnType<typeof setTimeout> | null = null;
  private ultimaDeteccao: Quad | null = null;
  private quadrosEstaveis = 0;
  private quadrosAusentes = 0;
  private capturaArmada = true;
  private idPagina = 0;
  private destruido = false;

  ngAfterViewInit(): void {
    if (this.autoiniciar()) void this.iniciarCamera();
  }

  async iniciarCamera(): Promise<void> {
    if (this.stream || this.processando()) return;
    if (!navigator.mediaDevices?.getUserMedia) {
      this.mensagem.set('Câmera indisponível. Abra em HTTPS ou escolha fotos do aparelho.');
      return;
    }
    try {
      this.stream = await navigator.mediaDevices.getUserMedia({
        audio: false,
        video: { facingMode: { ideal: 'environment' }, width: { ideal: 1080 }, height: { ideal: 1920 }, aspectRatio: { ideal: 0.75 } },
      });
      if (this.destruido) { this.pararCamera(); return; }
      const video = this.video?.nativeElement;
      if (!video) { this.pararCamera(); return; }
      video.srcObject = this.stream;
      await video.play();
      this.cameraAtiva.set(true);
      this.capturaArmada = true;
      this.mensagem.set('Mantenha a folha imóvel para captura automática.');
      this.agendarAnalise();
    } catch {
      this.pararCamera();
      this.mensagem.set('Não foi possível abrir a câmera. Verifique a permissão ou escolha fotos.');
    }
  }

  pararCamera(): void {
    if (this.temporizador) clearTimeout(this.temporizador);
    this.temporizador = null;
    this.stream?.getTracks().forEach(track => track.stop());
    this.stream = null;
    if (this.video) this.video.nativeElement.srcObject = null;
    this.cameraAtiva.set(false);
  }

  private agendarAnalise(): void {
    if (!this.stream || this.revisando() || this.destruido) return;
    this.temporizador = setTimeout(() => void this.analisarQuadro(), 220);
  }

  private async analisarQuadro(): Promise<void> {
    const video = this.video?.nativeElement;
    const canvas = this.visor?.nativeElement;
    if (!this.stream || this.revisando()) return;
    if (!video?.videoWidth || !canvas) { this.agendarAnalise(); return; }
    const largura = Math.min(video.videoWidth, 640);
    canvas.width = largura;
    canvas.height = Math.round(largura * video.videoHeight / video.videoWidth);
    const contexto = canvas.getContext('2d', { willReadFrequently: true });
    if (!contexto) return;
    contexto.drawImage(video, 0, 0, canvas.width, canvas.height);
    try {
      const { detectOnCanvas } = await import('@quannqit/doc-scanner');
      const deteccao = detectOnCanvas(canvas);
      if (deteccao && deteccao.confidence >= 0.45) {
        const pontos = deteccao.corners;
        contexto.strokeStyle = '#73e7f4';
        contexto.lineWidth = 3;
        contexto.beginPath();
        contexto.moveTo(pontos[0].x, pontos[0].y);
        pontos.slice(1).forEach(ponto => contexto.lineTo(ponto.x, ponto.y));
        contexto.closePath();
        contexto.stroke();
        const limite = Math.max(canvas.width, canvas.height) * 0.025;
        this.quadrosEstaveis = this.ultimaDeteccao?.every((ponto, indice) =>
          Math.hypot(ponto.x - pontos[indice].x, ponto.y - pontos[indice].y) < limite,
        ) ? this.quadrosEstaveis + 1 : 1;
        this.ultimaDeteccao = pontos;
        this.quadrosAusentes = 0;
        if (this.capturaArmada && this.quadrosEstaveis >= 4) {
          await this.capturar();
          return;
        }
      } else {
        this.ultimaDeteccao = null;
        this.quadrosEstaveis = 0;
        if (++this.quadrosAusentes >= 3) this.capturaArmada = true;
      }
    } catch {
      this.mensagem.set('Detecção indisponível. Use Capturar para enquadrar manualmente.');
    }
    this.agendarAnalise();
  }

  async capturar(): Promise<void> {
    const video = this.video?.nativeElement;
    if (!video?.videoWidth || this.revisando() || this.processando()) return;
    const origem = document.createElement('canvas');
    const escala = Math.min(1, 3000 / Math.max(video.videoWidth, video.videoHeight));
    origem.width = Math.round(video.videoWidth * escala);
    origem.height = Math.round(video.videoHeight * escala);
    origem.getContext('2d')?.drawImage(video, 0, 0, origem.width, origem.height);
    this.capturaArmada = false;
    this.ultimaDeteccao = null;
    this.quadrosEstaveis = 0;
    await this.revisar(origem);
  }

  async escolherFotos(evento: Event): Promise<void> {
    const entrada = evento.target as HTMLInputElement;
    this.filaFotos.push(...Array.from(entrada.files ?? []).filter(foto => foto.type.startsWith('image/')));
    entrada.value = '';
    if (!this.revisando()) await this.proximaFoto();
  }

  private async proximaFoto(): Promise<void> {
    const foto = this.filaFotos.shift();
    if (!foto) { this.agendarAnalise(); return; }
    try {
      const { toCanvas } = await import('@quannqit/doc-scanner');
      await this.revisar(await toCanvas(foto, 3000));
    } catch {
      this.mensagem.set('Não foi possível ler uma foto. Escolha JPEG, PNG ou WebP.');
      await this.proximaFoto();
    }
  }

  private async revisar(origem: HTMLCanvasElement): Promise<void> {
    this.origem = origem;
    const { detectOnCanvas, defaultQuad } = await import('@quannqit/doc-scanner');
    this.pontos.set(detectOnCanvas(origem)?.corners ?? defaultQuad(origem.width, origem.height));
    this.origemDimensoes.set({ largura: origem.width, altura: origem.height });
    this.previaOrigem.set(origem.toDataURL('image/jpeg', 0.8));
    this.revisando.set(true);
    this.mensagem.set('Ajuste os quatro cantos, se necessário, e confirme a página.');
  }

  moverPonto(indice: number, evento: PointerEvent): void {
    const svg = (evento.currentTarget as SVGCircleElement).ownerSVGElement;
    const pontos = this.pontos();
    if (!svg || !pontos) return;
    const matriz = svg.getScreenCTM();
    if (!matriz) return;
    const posicao = new DOMPoint(evento.clientX, evento.clientY).matrixTransform(matriz.inverse());
    const dimensoes = this.origemDimensoes();
    const x = Math.max(0, Math.min(dimensoes.largura, posicao.x));
    const y = Math.max(0, Math.min(dimensoes.altura, posicao.y));
    const novos = pontos.map((ponto, atual) => atual === indice ? { x, y } : ponto) as Quad;
    this.pontos.set(novos);
  }

  ajustarPontoTeclado(indice: number, evento: KeyboardEvent): void {
    const passos: Record<string, [number, number]> = {
      ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1],
    };
    const passo = passos[evento.key];
    const pontos = this.pontos();
    if (!passo || !pontos) return;
    evento.preventDefault();
    const dimensoes = this.origemDimensoes();
    const fator = evento.shiftKey ? 0.05 : 0.01;
    this.pontos.set(pontos.map((ponto, atual) => atual === indice ? {
      x: Math.max(0, Math.min(dimensoes.largura, ponto.x + passo[0] * dimensoes.largura * fator)),
      y: Math.max(0, Math.min(dimensoes.altura, ponto.y + passo[1] * dimensoes.altura * fator)),
    } : ponto) as Quad);
  }

  async confirmarPagina(): Promise<void> {
    const origem = this.origem;
    const pontos = this.pontos();
    if (!origem || !pontos || this.processando()) return;
    this.processando.set(true);
    try {
      const { scanImage, canvasToBlob } = await import('@quannqit/doc-scanner');
      const resultado = await scanImage(origem, { corners: pontos, mode: 'color', maxSide: 2480 });
      const imagem = await canvasToBlob(resultado.canvas, 'image/jpeg', 0.88);
      this.paginas.update(paginas => [...paginas, { id: ++this.idPagina, imagem, previa: URL.createObjectURL(imagem) }]);
      this.revisando.set(false);
      this.origem = null;
      this.previaOrigem.set('');
      this.pontos.set(null);
      this.mensagem.set('Página adicionada. Digitalize outra folha ou gere o PDF.');
      await this.proximaFoto();
    } catch {
      this.mensagem.set('Não foi possível processar a página. Ajuste os cantos e tente novamente.');
    } finally {
      this.processando.set(false);
    }
  }

  descartarCaptura(): void {
    this.revisando.set(false);
    this.origem = null;
    this.previaOrigem.set('');
    this.pontos.set(null);
    void this.proximaFoto();
  }

  moverPagina(indice: number, deslocamento: number): void {
    const paginas = [...this.paginas()];
    const destino = indice + deslocamento;
    if (destino < 0 || destino >= paginas.length) return;
    [paginas[indice], paginas[destino]] = [paginas[destino], paginas[indice]];
    this.paginas.set(paginas);
  }

  removerPagina(indice: number): void {
    const paginas = [...this.paginas()];
    const [removida] = paginas.splice(indice, 1);
    if (removida) URL.revokeObjectURL(removida.previa);
    this.paginas.set(paginas);
  }

  async gerarPdf(): Promise<void> {
    if (!this.paginas().length || this.revisando() || this.processando()) return;
    this.processando.set(true);
    try {
      const { toPdf } = await import('@quannqit/doc-scanner');
      const pdf = await toPdf(this.paginas().map(pagina => pagina.imagem), { pageSize: 'a4' });
      const nome = `digitalizacao-${new Date().toISOString().slice(0, 10)}.pdf`;
      this.pdfGerado.emit(new File([pdf], nome, { type: 'application/pdf' }));
      this.mensagem.set('PDF pronto para anexar.');
    } catch {
      this.mensagem.set('Não foi possível gerar o PDF. As páginas continuam disponíveis.');
    } finally {
      this.processando.set(false);
    }
  }

  cancelar(): void {
    this.cancelado.emit();
    this.ngOnDestroy();
  }

  ngOnDestroy(): void {
    this.destruido = true;
    this.pararCamera();
    this.paginas().forEach(pagina => URL.revokeObjectURL(pagina.previa));
    this.paginas.set([]);
  }
}
