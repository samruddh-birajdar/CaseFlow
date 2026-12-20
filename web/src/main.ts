import 'zone.js';
import { Component, ViewChild, ElementRef, HostListener } from '@angular/core';
import { bootstrapApplication } from '@angular/platform-browser';
import { FormsModule, ReactiveFormsModule, FormControl, Validators } from '@angular/forms';

import { seed } from './data';

type Row = (typeof seed)[number];
@Component({
  selector: 'app-root',
  imports: [FormsModule, ReactiveFormsModule],
  templateUrl: './view.html',
})
class App {
  preview =
    location.search === '?demo=local' || location.protocol === 'file:' || (location.hostname === 'localhost' && location.port === '4201');
  connected = this.preview;
  rows: Row[] = this.preview ? JSON.parse(sessionStorage.getItem('rows') || 'null') || seed : seed;
  filter = 'All';
  query = '';
  message = '';
  busy = false;
  current?: Row;
  creating = false;
  title = '';
  note = '';
  amount: number | null = null;
  statuses = ['All', 'Open', 'Review', 'Resolved'];
  tab = 0;
  panel = '';
  loading = !this.preview;
  issue = '';
  page = 0;
  size = 8;
  sortKey = 'id';
  direction = -1;
  lastFocus?: HTMLElement;
  @ViewChild('drawer', { static: true }) drawer!: ElementRef<HTMLDialogElement>;
  @ViewChild('search') search?: ElementRef<HTMLInputElement>;
  @HostListener('document:keydown', ['$event'])
  shortcut(e: KeyboardEvent) {
    if (e.key === '/' && !this.panel && this.search && !(e.target instanceof HTMLInputElement)) {
      e.preventDefault();
      this.search.nativeElement.focus();
    }
  }
  money(value: number) {
    return '₹' + value.toLocaleString('en-IN');
  }
  setTab(idx: number) {
    this.tab = idx;
    this.sortKey = 'id';
    this.direction = -1;
    this.reset();
    this.message = '';
    window.scrollTo(0, 0);
  }
  reset() {
    this.query = '';
    this.filter = 'All';
    this.page = 0;
  }
  choose(status: string) {
    this.filter = this.filter === status ? 'All' : status;
    this.page = 0;
  }
  order(key: string) {
    this.direction = key === this.sortKey ? -this.direction : 1;
    this.sortKey = key;
    this.page = 0;
  }
  subset(s: string) {
    return this.rows.filter((r) => s === 'All' || r.status === s);
  }
  sum(s: string) {
    return this.subset(s).reduce((total, r) => total + r.amount, 0);
  }
  percent(s: string) {
    return Math.round((this.subset(s).length * 100) / (this.rows.length || 1));
  }
  get shown() {
    const q = this.query.toLowerCase().trim();
    const key = this.sortKey as keyof Row;
    return this.subset(this.activeFilter)
      .filter((r) => (r.id + ' ' + r.title).toLowerCase().includes(q))
      .sort(
        (a, b) =>
          this.direction *
          (key === 'amount'
            ? a.amount - b.amount
            : String(a[key]).localeCompare(String(b[key]), 'en', { numeric: true })),
      );
  }
  get visible() {
    return this.shown.slice(this.page * this.size, (this.page + 1) * this.size);
  }
  get end() {
    return Math.min((this.page + 1) * this.size, this.shown.length);
  }
  show(panel: string) {
    this.panel = panel;
    this.message = '';
    this.issue = '';
    if (!this.drawer.nativeElement.open) {
      this.lastFocus = document.activeElement as HTMLElement;
      this.drawer.nativeElement.showModal();
    }
    this.drawer.nativeElement.scrollTop = 0;
    setTimeout(() =>
      this.drawer.nativeElement
        .querySelector<HTMLElement>('input:not([type=file]),textarea,select')
        ?.focus(),
    );
  }
  close() {
    if (this.busy) return;
    this.panel = '';
    this.creating = false;
    this.current = undefined;
    this.drawer.nativeElement.close();
    this.lastFocus?.focus();
  }
  waking = false;
  // Only retry initial workspace reads. Never automatically replay a write.
  private async initialRows() {
    const deadline = Date.now() + 150_000;
    for (;;) {
      try {
        return await this.api();
      } catch (error) {
        if (this.connected || Date.now() >= deadline ||
            (error instanceof Response && error.status < 500 && ![408,429].includes(error.status))) throw error;
        this.waking = true;
        await new Promise(resolve => setTimeout(resolve, 4000));
      }
    }
  }
  async load() {
    const timer = setTimeout(() => this.waking = true, 3500);
    this.loading = true;
    this.issue = '';
    try {
      if (!this.preview) {
        this.rows = await this.initialRows();
        this.connected = true;
      }
      this.page = 0;
    } catch {
      this.issue = 'Could not load cases. Check your role and password or retry.';
    } finally {
      clearTimeout(timer);
      this.waking = false;
      this.loading = false;
    }
  }
  board = localStorage.getItem('caseView') === 'board';
  changeView(board: boolean) {
    this.board = board;
    this.page = 0;
    localStorage.setItem('caseView', board ? 'board' : 'list');
  }
  get lanes() {
    return this.statuses.slice(1).filter((s) => this.activeFilter === 'All' || s === this.activeFilter);
  }
  lane(s: string) {
    return this.shown.filter((r) => r.status === s);
  }
  timestamp(t: string) {
    return new Date(t).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' });
  }
  get activeFilter() {
    return this.tab === 1 ? 'Review' : this.filter;
  }
  constructor() {
    if (!this.preview) this.load();
  }
  kind(r: Row) {
    return /card/i.test(r.title)
      ? 'credit-card'
      : /atm/i.test(r.title)
        ? 'banknote'
        : /refund/i.test(r.title)
          ? 'undo-2'
          : /transfer/i.test(r.title)
            ? 'arrow-left-right'
            : /fee/i.test(r.title)
              ? 'receipt'
              : 'file-text';
  }
  get blocked() {
    return this.role !== (this.current?.status === 'Review' ? 'checker' : 'maker');
  }
  get requiredRole() {
    return this.current?.status === 'Review' ? 'checker' : 'maker';
  }
  async switchRole() {
    this.role = this.requiredRole;
    this.password = '';
    this.issue = '';
    if (this.current) await this.open(this.current);
  }
  async applyAccess() {
    this.password = this.draftPassword;
    this.role = this.draftRole;
    this.draftPassword = '';
    await this.load();
    if (!this.issue) {
      this.close();
      this.message = 'Viewing cases as ' + this.role;
    }
  }
  draftPassword = '';
  draftRole = 'maker';
  access() {
    this.draftRole = this.role;
    this.draftPassword = this.password;
    this.show('access');
  }
  review = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.maxLength(100)],
  });
  role = 'maker';
  password = '';
  history: { actor: string; action: string; note: string; time?: string }[] = [];
  async token() {
    const res = await fetch('/token', {
      signal: AbortSignal.timeout(45000),
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ user: this.role, password: this.password }),
    });
    if (!res.ok) throw res;
    return 'Bearer ' + (await res.json()).token;
  }
  async api(command?: object): Promise<Row[]> {
    const Authorization = await this.token();
    const response = await fetch(
      '/api',
      command
        ? {
            method: 'POST',
            headers: { Authorization, 'Content-Type': 'application/json' },
            body: JSON.stringify(command),
          }
        : { headers: { Authorization }, signal: AbortSignal.timeout(45000) },
    );
    if (!response.ok) throw response;
    return response.json();
  }
  async open(r?: Row) {
    if (!this.connected || this.loading) return;
    this.review.reset();
    this.history = [];
    this.show('record');
    this.current = r;
    this.creating = !r;
    this.title = '';
    this.note = '';
    this.amount = null;
    this.message = '';
    if (r && this.preview) {
      this.history = r.note
        ? r.note
            .split(' → ')
            .map((note, i) => ({ actor: i ? 'checker' : 'maker', action: i ? 'Resolved' : 'Review', note }))
        : [];
    }
    if (r && !this.preview) {
      try {
        const result = await fetch('/api/' + r.id + '/history', {
          headers: { Authorization: await this.token() },
        });
        if (!result.ok) throw Error();
        const events = await result.json();
        if (this.current === r) this.history = events;
      } catch {
        if (this.current === r) this.issue = 'History unavailable. Check access.';
      }
    }
  }
  async save() {
    if (this.busy || !this.connected) return;
    this.issue = '';
    const r = this.current;
    const amount = this.amount || 0;
    const title = this.title.trim(),
      note = this.review.value.trim();
    const id = r?.id || 'CF-' + (1 + Math.max(1086, ...this.rows.map((x) => Number(x.id.split('-')[1]))));

    if (!r) {
      if (amount < 1 || amount > 10000000 || !Number.isInteger(amount)) {
        this.issue = 'Enter a whole amount between ₹1 and ₹1,00,00,000.';
        return;
      }
    }
    if (this.role !== (r?.status === 'Review' ? 'checker' : 'maker')) {
      this.message =
        'Close and select the ' + (r?.status === 'Review' ? 'checker' : 'maker') + ' role first.';
      return;
    }
    if (r && (!note || this.review.invalid)) {
      this.issue = 'Add a review note.';
      return;
    }
    const action = !r ? 'create' : r.status === 'Open' ? 'Review' : 'Resolved';
    const next = r
      ? { ...r, status: action, note: [r.note, note].filter(Boolean).join(' → ') }
      : { id, title, amount, status: 'Open', note: '' };
    if (this.creating && (!title || this.rows.length >= 200)) {
      this.issue = !title ? 'Enter a case title.' : 'This workspace has reached 200 records.';
      return;
    }
    this.busy = true;
    try {
      this.rows = this.preview
        ? r
          ? this.rows.map((x) => (x.id === id ? next : x))
          : [next, ...this.rows]
        : await this.api({ id, title, amount, action, note });
      if (this.preview) sessionStorage.setItem('rows', JSON.stringify(this.rows));
      this.message = id + ' · ' + next.status;
      this.busy = false;
      this.close();
      this.reset();
      if (action === 'create') this.tab = 0;
    } catch {
      this.issue = 'Update failed. Refresh and check the record before retrying.';
    } finally {
      this.busy = false;
    }
  }
  export() {
    const content = [
      'Reference,Amount_INR,Status',
      ...this.shown.map((x) => [x.id, x.amount, x.status].join(',')),
    ].join('\n');
    const a = document.createElement('a');
    a.href = URL.createObjectURL(new Blob([content], { type: 'text/csv' }));
    a.download = 'CaseFlow.csv';
    a.click();
    URL.revokeObjectURL(a.href);
  }
}
bootstrapApplication(App);
