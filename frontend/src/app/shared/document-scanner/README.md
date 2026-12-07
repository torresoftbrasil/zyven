# Scanner de documentos

Componente Angular autônomo, usado nos anexos das subetapas de Implantações. Captura pela câmera
quando a folha fica estável, permite captura manual ou seleção de fotos, oferece
ajuste dos quatro cantos, corrige perspectiva e iluminação e ordena as páginas
antes de produzir um único PDF A4.

O componente emite `pdfGerado: File` (MIME `application/pdf`) para o consumidor
repassar ao mesmo fluxo de upload usado por arquivos escolhidos pelo usuário.
O evento `cancelado` permite fechar o scanner. Nenhum documento é enviado ao
servidor pelo componente; as imagens ficam na memória do navegador até a saída.

Ao integrar, importe `DocumentScannerComponent` no componente de upload e use:

```html
<app-document-scanner
  (pdfGerado)="anexarArquivo($event)"
  (cancelado)="fecharScanner()"
/>
```

A câmera exige HTTPS ou `localhost` e permissão do usuário. A detecção pode
falhar quando a folha e o fundo têm pouco contraste; nesse caso os cantos
podem ser ajustados manualmente. A dependência de processamento é
`@quannqit/doc-scanner@0.2.3` (MIT), isolada neste componente e carregada
sob demanda. Antes de integrar aos uploads, validar captura em iPhone Safari
e Chrome Android com documentos reais e diferentes condições de luz.
