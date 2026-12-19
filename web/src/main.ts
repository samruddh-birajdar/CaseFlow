import 'zone.js';
import {Component} from '@angular/core';
import {bootstrapApplication} from '@angular/platform-browser';
import {FormsModule} from '@angular/forms';
import {DecimalPipe} from '@angular/common';
import {seed} from './data';

type Row = typeof seed[number];
@Component({selector:'app-root', imports:[FormsModule,DecimalPipe],templateUrl:'./view.html'})
class App {
  preview=location.hostname.endsWith('.vercel.app') || location.protocol==='file:' || location.port==='4201';
  rows:Row[]=this.preview?JSON.parse(sessionStorage.getItem('rows')||'null')||seed:[];
  filter='All'; query=''; message=''; busy=false;
  current?:Row;
  creating=false; title=''; note=''; amount:number|null=null;
  statuses=['All','Open','Review','Resolved'];
  constructor(){ if(!this.preview) this.load(); }
  async load(){
    try {this.rows=await this.api();} catch {this.message='Cannot connect to Spring Boot. Refresh to retry.';}
  }
  async api(command?:object):Promise<Row[]>{
    const response=await fetch('/api',command?{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(command)}:{});
    if(!response.ok) throw Error();
    return response.json();
  }
  count(status:string){return this.rows.filter(r=>r.status===status).length}
  get shown(){return this.rows.filter(r=>(this.filter==='All'||r.status===this.filter)&&
    (r.id+' '+r.title).toLowerCase().includes(this.query.toLowerCase().trim()));}
  open(r?:Row){this.current=r;this.creating=!r;this.title='';this.note='';this.amount=null;this.message='';}
  close(){this.creating=false;this.current=undefined;}
  async save(){
    if(this.busy)return;
    const r=this.current;
    const amount=this.amount||0;
    const title=this.title.trim(),note=this.note.trim();
    const id=r?.id||'CF-'+(1+Math.max(1086,...this.rows.map(x=>Number(x.id.split('-')[1]))));
    
    if(!r){if(amount<1||amount>10000000||!Number.isInteger(amount)){this.message='Enter a whole amount from 1 to 10,000,000.';return;}}
    if(r&&!note){this.message='Add a review note.';return;}
    const action=!r?'create':r.status==='Open'?'Review':'Resolved';
    const next=r?{...r,status:action,note:[r.note,note].filter(Boolean).join(' → ')}:{id,title,amount,status:'Open',note:''};
    if(this.creating&&(!title||this.rows.length>=200)){this.message='Enter a name or check the 200-record limit.';return;}
    this.busy=true;
    try{
      this.rows=this.preview?(r?this.rows.map(x=>x.id===id?next:x):[next,...this.rows]):
        await this.api({id,title,amount,action,note});
      if(this.preview)sessionStorage.setItem('rows',JSON.stringify(this.rows));
      this.message=id+' · '+next.status;
      this.close();this.query='';this.filter='All';
    }catch{this.message='Update failed. Refresh and check the record before retrying.';}
    finally{this.busy=false;}
  }
  export(){
    const content=['Reference,Amount_INR,Status',...this.shown.map(x=>[x.id,x.amount,x.status].join(','))].join('\n');
    const a=document.createElement('a');a.href=URL.createObjectURL(new Blob([content],{type:'text/csv'}));
    a.download='CaseFlow.csv';a.click();URL.revokeObjectURL(a.href);
  }
}
bootstrapApplication(App);
