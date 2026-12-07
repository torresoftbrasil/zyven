import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { DocumentScannerComponent } from './document-scanner';

vi.mock('@quannqit/doc-scanner', async importOriginal => ({
  ...await importOriginal<typeof import('@quannqit/doc-scanner')>(),
  toPdf: vi.fn(async () => new Blob(['%PDF-1.4\n'], { type: 'application/pdf' })),
}));

describe('DocumentScannerComponent', () => {
  it('inicia a câmera ao abrir o scanner em modo automático', async () => {
    await TestBed.configureTestingModule({ imports: [DocumentScannerComponent] }).compileComponents();
    const fixture = TestBed.createComponent(DocumentScannerComponent);
    const iniciar = vi.spyOn(fixture.componentInstance, 'iniciarCamera').mockResolvedValue();
    fixture.componentRef.setInput('autoiniciar', true);
    fixture.componentRef.setInput('telaCheia', true);
    fixture.detectChanges();
    expect(iniciar).toHaveBeenCalledOnce();
    expect(fixture.nativeElement.querySelector('.scanner.fullscreen')).not.toBeNull();
    fixture.destroy();
  });

  it('reordena páginas e entrega um único File PDF ao consumidor', async () => {
    await TestBed.configureTestingModule({ imports: [DocumentScannerComponent] }).compileComponents();
    const fixture = TestBed.createComponent(DocumentScannerComponent);
    const scanner = fixture.componentInstance;
    const primeira = new Blob(['primeira'], { type: 'image/jpeg' });
    const segunda = new Blob(['segunda'], { type: 'image/jpeg' });
    scanner.paginas.set([
      { id: 1, imagem: primeira, previa: 'data:image/jpeg,primeira' },
      { id: 2, imagem: segunda, previa: 'data:image/jpeg,segunda' },
    ]);
    scanner.moverPagina(1, -1);
    expect(scanner.paginas().map(pagina => pagina.id)).toEqual([2, 1]);

    const arquivos: File[] = [];
    scanner.pdfGerado.subscribe(arquivo => arquivos.push(arquivo));
    await scanner.gerarPdf();

    const { toPdf } = await import('@quannqit/doc-scanner');
    expect(toPdf).toHaveBeenCalledWith([segunda, primeira], { pageSize: 'a4' });
    expect(arquivos).toHaveLength(1);
    expect(arquivos[0].type).toBe('application/pdf');
    expect(arquivos[0].name).toMatch(/^digitalizacao-\d{4}-\d{2}-\d{2}\.pdf$/);
    fixture.destroy();
  });
});
