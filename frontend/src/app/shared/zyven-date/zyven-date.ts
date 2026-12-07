import { Component, computed, ElementRef, HostListener, input, output, signal } from '@angular/core';

interface CalendarDay { date: string; day: number; inMonth: boolean; }

@Component({
  selector: 'app-zyven-date',
  standalone: true,
  template: `
    <div class="zy-date" [class.align-end]="align() === 'end'" [class.drop-up]="openAbove()">
      @if (name()) { <input type="hidden" [name]="name()" [value]="value()"> }
      <button type="button" class="zy-date-trigger" [attr.aria-label]="ariaLabel()" [attr.aria-expanded]="open()" aria-haspopup="dialog" (click)="toggle()" (keydown.escape)="open.set(false)"><span>{{ displayValue() }}</span><span aria-hidden="true">▦</span></button>
      @if (open()) {
        <div class="zy-calendar" role="dialog" [attr.aria-label]="ariaLabel()">
          <header><button type="button" aria-label="Mês anterior" (click)="shiftMonth(-1)">‹</button><strong>{{ monthLabel() }}</strong><button type="button" aria-label="Próximo mês" (click)="shiftMonth(1)">›</button></header>
          <div class="zy-days">@for (day of weekLabels; track day) { <span>{{ day }}</span> }</div>
          <div class="zy-days">@for (day of days(); track day.date) { <button type="button" [class.outside]="!day.inMonth" [class.selected]="day.date === value()" [attr.aria-label]="day.date" (click)="choose(day.date)">{{ day.day }}</button> }</div>
          <footer><button type="button" (click)="choose('')">LIMPAR</button><button type="button" (click)="choose(localToday())">HOJE</button></footer>
        </div>
      }
    </div>`,
  styles: [`
    :host{display:block;min-width:0}.zy-date{position:relative;min-width:0}
    .zy-date-trigger{display:flex;align-items:center;justify-content:space-between;gap:10px;width:100%;min-height:44px;padding:9px 12px;border:1px solid #71dce66b;border-radius:8px;background:#102b36;color:#e4f9fb;text-align:left;font:12px Manrope,Arial,sans-serif;cursor:pointer}
    .zy-date-trigger span:last-child{color:#8debf2;font-size:18px}.zy-date-trigger:hover,.zy-date-trigger[aria-expanded=true]{border-color:#8debf2;background:#153742}
    .zy-calendar{position:absolute;z-index:80;top:calc(100% + 5px);left:0;width:min(340px,calc(100vw - 30px));padding:10px;border:1px solid #7fe5ef77;border-radius:10px;background:#0b202b;box-shadow:0 18px 42px #000b;color:#e4f9fb;animation:zy-calendar-in .2s ease both}
    .align-end .zy-calendar{left:auto;right:0}.drop-up .zy-calendar{top:auto;bottom:calc(100% + 5px)}
    header{display:flex;align-items:center;justify-content:space-between;gap:6px;margin-bottom:7px}header strong{font:12px Manrope,Arial,sans-serif;text-transform:capitalize}
    header button{width:44px;height:44px;border:0;border-radius:6px;background:#173642;color:#c6f5fb;font-size:24px;cursor:pointer}
    .zy-days{display:grid;grid-template-columns:repeat(7,minmax(0,1fr));gap:2px;text-align:center}.zy-days span{padding:6px 0;color:#7eabb8;font:9px monospace}
    .zy-days button{min-height:44px;padding:0;border:0;border-radius:6px;background:transparent;color:#d1edf2;font:11px Manrope,Arial,sans-serif;cursor:pointer}.zy-days button.outside{color:#67828b}.zy-days button:hover,.zy-days button.selected{background:#45cce231;color:#fff}
    footer{display:flex;justify-content:space-between;gap:7px;margin-top:9px}footer button{min-height:40px;padding:0 10px;border:1px solid #6fd7e849;border-radius:6px;background:#12313c;color:#a9e8ef;font:9px monospace;cursor:pointer}
    button:focus-visible{outline:2px solid #a4f7ff;outline-offset:2px}@keyframes zy-calendar-in{from{opacity:0;transform:translateY(-6px)}to{opacity:1;transform:none}}@media(prefers-reduced-motion:reduce){.zy-calendar{animation:none}}
  `],
})
export class ZyvenDate {
  readonly value = input('');
  readonly name = input('');
  readonly ariaLabel = input('Selecionar data');
  readonly align = input<'start' | 'end'>('start');
  readonly valueChange = output<string>();
  readonly open = signal(false);
  readonly openAbove = signal(false);
  readonly month = signal(new Date(new Date().getFullYear(), new Date().getMonth(), 1));
  readonly weekLabels = ['DOM', 'SEG', 'TER', 'QUA', 'QUI', 'SEX', 'SÁB'];
  readonly days = computed<CalendarDay[]>(() => {
    const first = this.month();
    const start = new Date(first.getFullYear(), first.getMonth(), 1 - first.getDay());
    return Array.from({ length: 42 }, (_, index) => {
      const current = new Date(start.getFullYear(), start.getMonth(), start.getDate() + index);
      return { date: this.iso(current), day: current.getDate(), inMonth: current.getMonth() === first.getMonth() };
    });
  });

  constructor(private readonly element: ElementRef<HTMLElement>) {}

  displayValue(): string { const value = this.value(); return /^\d{4}-\d{2}-\d{2}$/.test(value) ? `${value.slice(8, 10)}/${value.slice(5, 7)}/${value.slice(0, 4)}` : 'Selecionar data'; }
  monthLabel(): string { return new Intl.DateTimeFormat('pt-BR', { month: 'long', year: 'numeric' }).format(this.month()); }
  localToday(): string { return this.iso(new Date()); }
  toggle(): void {
    if (!this.open()) {
      this.openAbove.set(this.element.nativeElement.getBoundingClientRect().bottom > window.innerHeight - 370);
      const value = this.value();
      if (/^\d{4}-\d{2}-\d{2}$/.test(value)) this.month.set(new Date(Number(value.slice(0, 4)), Number(value.slice(5, 7)) - 1, 1));
    }
    this.open.update(current => !current);
  }
  shiftMonth(amount: number): void { const date = this.month(); this.month.set(new Date(date.getFullYear(), date.getMonth() + amount, 1)); }
  choose(date: string): void { this.open.set(false); this.valueChange.emit(date); }
  private iso(date: Date): string { return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`; }

  @HostListener('document:pointerdown', ['$event'])
  closeOutside(event: PointerEvent): void { if (!this.element.nativeElement.contains(event.target as Node)) this.open.set(false); }
  @HostListener('document:keydown.escape')
  closeEscape(): void { this.open.set(false); }
}
