import { Component, ElementRef, HostListener, input, output, signal } from '@angular/core';

export interface ZyvenOption { value: string; label: string; }

@Component({
  selector: 'app-zyven-select',
  standalone: true,
  template: `
    <div class="zy-select" [class.drop-up]="openAbove()">
      @if (name()) { <input type="hidden" [name]="name()" [value]="value()"> }
      <button type="button" class="zy-select-trigger" [attr.aria-label]="ariaLabel()" [attr.aria-expanded]="open()" aria-haspopup="listbox" (click)="toggle()" (keydown.escape)="close()" (keydown.arrowdown)="openWithKeyboard($event)">
        <span>{{ selectedLabel() }}</span><span class="chevron" aria-hidden="true">⌄</span>
      </button>
      @if (open()) {
        <div class="zy-select-menu" role="listbox" [attr.aria-label]="ariaLabel()" (keydown.escape)="close()">
          @for (option of options(); track option.value) {
            <button type="button" role="option" [attr.aria-selected]="value() === option.value" (click)="choose(option.value)">{{ option.label }}</button>
          }
        </div>
      }
    </div>`,
  styles: [`
    :host{display:block;min-width:0}.zy-select{position:relative;min-width:0}
    .zy-select-trigger{display:flex;align-items:center;justify-content:space-between;gap:10px;width:100%;min-height:44px;padding:9px 12px;border:1px solid #71dce66b;border-radius:8px;background:#102b36;color:#e4f9fb;text-align:left;font:12px Manrope,Arial,sans-serif;cursor:pointer}
    .zy-select-trigger:hover,.zy-select-trigger[aria-expanded=true]{border-color:#8debf2;background:#153742}
    .zy-select-trigger span:first-child{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.chevron{flex:none;color:#8debf2;font-size:18px}
    .zy-select-menu{position:absolute;z-index:80;top:calc(100% + 5px);left:0;right:0;min-width:max(100%,160px);max-height:min(280px,45dvh);overflow:auto;padding:5px;border:1px solid #7fe5ef77;border-radius:9px;background:#0b202b;box-shadow:0 18px 42px #000b;scrollbar-width:none;animation:zy-select-in .2s ease both}.drop-up .zy-select-menu{top:auto;bottom:calc(100% + 5px)}
    .zy-select-menu::-webkit-scrollbar{display:none}.zy-select-menu button{display:block;width:100%;min-height:44px;padding:9px 10px;border:0;border-radius:5px;background:transparent;color:#cbe9ee;text-align:left;font:12px Manrope,Arial,sans-serif;cursor:pointer}
    .zy-select-menu button:hover,.zy-select-menu button[aria-selected=true]{background:#45cce224;color:#f0fcff}
    button:focus-visible{outline:2px solid #a4f7ff;outline-offset:2px}@keyframes zy-select-in{from{opacity:0;transform:translateY(-6px)}to{opacity:1;transform:none}}@media(prefers-reduced-motion:reduce){.zy-select-menu{animation:none}}
  `],
})
export class ZyvenSelect {
  readonly options = input.required<ZyvenOption[]>();
  readonly value = input('');
  readonly name = input('');
  readonly ariaLabel = input('Selecionar opção');
  readonly placeholder = input('Selecione');
  readonly valueChange = output<string>();
  readonly open = signal(false);
  readonly openAbove = signal(false);

  constructor(private readonly element: ElementRef<HTMLElement>) {}

  selectedLabel(): string { return this.options().find(item => item.value === this.value())?.label ?? this.placeholder(); }
  toggle(): void { if (!this.open()) this.openAbove.set(this.element.nativeElement.getBoundingClientRect().bottom > window.innerHeight - 300); this.open.update(value => !value); }
  openWithKeyboard(event: Event): void { event.preventDefault(); if (!this.open()) this.toggle(); requestAnimationFrame(() => this.element.nativeElement.querySelector<HTMLButtonElement>('.zy-select-menu button')?.focus()); }
  close(): void { this.open.set(false); }
  choose(value: string): void { this.open.set(false); this.valueChange.emit(value); }

  @HostListener('document:pointerdown', ['$event'])
  closeOutside(event: PointerEvent): void { if (!this.element.nativeElement.contains(event.target as Node)) this.close(); }
  @HostListener('document:keydown.escape')
  closeEscape(): void { this.close(); }
}
