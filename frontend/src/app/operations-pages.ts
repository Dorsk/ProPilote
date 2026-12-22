import { Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ItineraryLinks } from './itinerary-links';
import { Api, Appointment, Customer, InventoryItem, Job } from './api';

@Component({standalone:true,imports:[ReactiveFormsModule],template:`
<main class="p-4 max-w-3xl mx-auto space-y-5">
  <div><h1 class="text-2xl font-bold text-ink">Clients</h1><p class="text-sm text-mute">Coordonnées et consentement aux relances</p></div>
  @if(error()){<p role="alert" class="text-danger text-sm">{{error()}}</p>}
  <label class="block text-sm font-semibold">Rechercher<input class="field mt-2" type="search" [value]="query()" (input)="search($any($event.target).value)" placeholder="Nom, ville, téléphone…"></label>
  <section class="space-y-3">
    @for(c of rows();track c.id){<div class="panel space-y-2"><div><div class="font-semibold">{{c.name}}</div><div class="text-sm text-mute">{{c.address}} {{c.postcode}} {{c.city}} · {{c.phone}}</div></div><button type="button" class="secondary" (click)="edit(c)">Modifier</button></div>}
    @if(rows().length===0){<p class="panel text-mute">{{query()?'Aucun client trouvé.':'Aucun client.'}}</p>}
  </section>
  <form id="customer-form" class="panel space-y-4 scroll-mt-20" [formGroup]="form" (ngSubmit)="save()">
    <h2 class="text-lg font-semibold">{{editingId()?'Modifier le client':'Nouveau client'}}</h2>
    <label class="block text-sm font-semibold">Nom<input class="field mt-2" formControlName="name"></label>
    <label class="block text-sm font-semibold">E-mail<input class="field mt-2" type="email" formControlName="email"></label>
    <label class="block text-sm font-semibold">Téléphone<input class="field mt-2" formControlName="phone"></label>
    <label class="block text-sm font-semibold">Adresse<input class="field mt-2" formControlName="address"></label>
    <div class="grid grid-cols-2 gap-3"><label class="block text-sm font-semibold">Code postal<input class="field mt-2" formControlName="postcode"></label><label class="block text-sm font-semibold">Ville<input class="field mt-2" formControlName="city"></label></div>
    <label class="flex items-center gap-3 min-h-14 text-sm"><input type="checkbox" formControlName="followUpConsent">Autorise les relances</label>
    <button class="primary">{{editingId()?'Enregistrer':'Ajouter le client'}}</button>
    @if(editingId()){<button type="button" class="secondary" (click)="cancel()">Annuler</button>}
  </form>
</main>`})
export class CustomersPage implements OnInit {
  private api=inject(Api);private fb=inject(FormBuilder);
  rows=signal<Customer[]>([]);error=signal('');query=signal('');editingId=signal<string|null>(null);
  form=this.fb.nonNullable.group({name:['',Validators.required],email:['',Validators.email],phone:[''],address:[''],postcode:[''],city:[''],followUpConsent:[false]});
  ngOnInit(){this.reload();}
  search(value:string){this.query.set(value);this.reload();}
  reload(){const q=this.query();this.api.customers(q).subscribe({next:r=>{if(q===this.query())this.rows.set(r);},error:()=>this.error.set('Chargement impossible.')});}
  edit(c:Customer){this.editingId.set(c.id);this.form.setValue({name:c.name,email:c.email??'',phone:c.phone??'',address:c.address??'',postcode:c.postcode??'',city:c.city??'',followUpConsent:c.followUpConsent});document.getElementById('customer-form')?.scrollIntoView();}
  cancel(){this.editingId.set(null);this.form.reset();this.error.set('');}
  save(){
    if(this.form.invalid){this.error.set('Vérifiez le nom et l’adresse e-mail.');return;}
    const id=this.editingId(),body=this.form.getRawValue();
    (id?this.api.updateCustomer(id,body):this.api.createCustomer(body)).subscribe({next:()=>{this.cancel();this.reload();},error:()=>this.error.set('Enregistrement impossible.')});
  }
}

@Component({standalone:true,imports:[ReactiveFormsModule],template:`
<main class="p-4 max-w-3xl mx-auto space-y-5">
  <div><h1 class="text-2xl font-bold text-ink">Chantiers</h1><p class="text-sm text-mute">Travaux rattachés à vos clients</p></div>
  @if(error()){<p role="alert" class="text-danger text-sm">{{error()}}</p>}
  <label class="block text-sm font-semibold">Rechercher<input class="field mt-2" type="search" [value]="query()" (input)="query.set($any($event.target).value)" placeholder="Intitulé, adresse, client…"></label>
  <section class="space-y-3">
    @for(j of visible();track j.id){<div class="panel space-y-2"><div><div class="font-semibold">{{j.title}}</div><div class="text-sm text-mute">{{customerName(j.customerId)}} · {{statusLabel(j.status)}} · {{j.address}}</div></div><button type="button" class="secondary" (click)="edit(j)">Modifier</button></div>}
    @if(visible().length===0){<p class="panel text-mute">{{query()?'Aucun chantier trouvé.':'Aucun chantier.'}}</p>}
  </section>
  <form id="job-form" class="panel space-y-4 scroll-mt-20" [formGroup]="form" (ngSubmit)="save()">
    <h2 class="text-lg font-semibold">{{editingId()?'Modifier le chantier':'Nouveau chantier'}}</h2>
    @if(!editingId()){<label class="block text-sm font-semibold">Client<select class="field mt-2" formControlName="customerId"><option value="">Sélectionner un client</option>@for(c of customers();track c.id){<option [value]="c.id">{{c.name}}</option>}</select></label>}
    <label class="block text-sm font-semibold">Intitulé<input class="field mt-2" formControlName="title"></label>
    <label class="block text-sm font-semibold">Adresse<input class="field mt-2" formControlName="address"></label>
    @if(editingId()){<label class="block text-sm font-semibold">Statut<select class="field mt-2" formControlName="status">@for(s of statuses;track s.value){<option [value]="s.value">{{s.label}}</option>}</select></label>}
    <button class="primary">{{editingId()?'Enregistrer':'Créer le chantier'}}</button>
    @if(editingId()){<button type="button" class="secondary" (click)="cancel()">Annuler</button>}
  </form>
</main>`})
export class JobsPage implements OnInit {
  private api=inject(Api);private fb=inject(FormBuilder);
  readonly statuses=[{value:'OPEN',label:'Ouvert'},{value:'IN_PROGRESS',label:'En cours'},{value:'DONE',label:'Terminé'},{value:'CANCELLED',label:'Annulé'}];
  rows=signal<Job[]>([]);customers=signal<Customer[]>([]);error=signal('');query=signal('');editingId=signal<string|null>(null);
  form=this.fb.nonNullable.group({customerId:['',Validators.required],title:['',Validators.required],address:[''],status:['OPEN']});
  ngOnInit(){this.reload();this.api.customers().subscribe({next:r=>this.customers.set(r)});}
  reload(){this.api.jobs().subscribe({next:r=>this.rows.set(r),error:()=>this.error.set('Chargement impossible.')});}
  customerName(id:string){return this.customers().find(c=>c.id===id)?.name??'Client';}
  statusLabel(status:string){return this.statuses.find(s=>s.value===status)?.label??status;}
  visible(){const q=this.query().trim().toLowerCase();return q?this.rows().filter(j=>`${j.title} ${j.address??''} ${this.customerName(j.customerId)}`.toLowerCase().includes(q)):this.rows();}
  edit(j:Job){this.editingId.set(j.id);this.form.setValue({customerId:j.customerId,title:j.title,address:j.address??'',status:j.status});document.getElementById('job-form')?.scrollIntoView();}
  cancel(){this.editingId.set(null);this.form.reset();this.error.set('');}
  save(){
    if(this.form.invalid){this.error.set('Sélectionnez un client et indiquez un intitulé.');return;}
    const id=this.editingId(),v=this.form.getRawValue();
    const request=id?this.api.updateJob(id,{title:v.title,address:v.address,status:v.status}):this.api.createJob({customerId:v.customerId,title:v.title,address:v.address});
    request.subscribe({next:()=>{this.cancel();this.reload();},error:()=>this.error.set('Enregistrement impossible.')});
  }
}

@Component({standalone:true,imports:[ReactiveFormsModule,ItineraryLinks],template:`<main class="p-4 max-w-3xl mx-auto space-y-5"><div><h1 class="text-2xl font-bold text-ink">Planning</h1><p class="text-sm text-mute">Rendez-vous des prochaines semaines</p></div>@if(error()){<p role="alert" class="text-danger text-sm">{{error()}}</p>}<section class="space-y-3">@for(a of rows();track a.id){<div class="panel flex justify-between gap-3"><div><div class="font-semibold">{{customerName(a.customerId)}}</div><div class="text-sm text-mute">{{a.city}} {{a.postcode}} · {{a.status}}</div></div><time class="text-brand font-semibold">{{format(a.startsAt)}}</time></div>@if(a.address&&a.status!=='CANCELLED'){<app-itinerary-links [address]="a.address+', '+a.postcode+' '+a.city" />}}@if(rows().length===0){<p class="panel text-mute">Aucun rendez-vous prévu.</p>}</section><form id="new-appointment" class="panel space-y-4 scroll-mt-20" [formGroup]="form" (ngSubmit)="save()"><h2 class="text-lg font-semibold">Nouveau rendez-vous</h2><label class="block text-sm font-semibold">Client<select class="field mt-2" formControlName="customerId"><option value="">Sélectionner un client</option>@for(c of customers();track c.id){<option [value]="c.id">{{c.name}}</option>}</select></label><label class="block text-sm font-semibold">Début<input class="field mt-2" type="datetime-local" formControlName="startsAt"></label><label class="block text-sm font-semibold">Fin<input class="field mt-2" type="datetime-local" formControlName="endsAt"></label><div class="grid grid-cols-2 gap-3"><label class="block text-sm font-semibold">Code postal<input class="field mt-2" formControlName="postcode"></label><label class="block text-sm font-semibold">Ville<input class="field mt-2" formControlName="city"></label></div><button class="primary">Créer le rendez-vous</button></form></main>`})
export class AppointmentsPage implements OnInit {private api=inject(Api);private fb=inject(FormBuilder);rows=signal<Appointment[]>([]);customers=signal<Customer[]>([]);error=signal('');form=this.fb.nonNullable.group({customerId:['',Validators.required],startsAt:['',Validators.required],endsAt:['',Validators.required],postcode:[''],city:['']});ngOnInit(){this.reload();this.api.customers().subscribe({next:r=>this.customers.set(r)});}reload(){this.api.appointments().subscribe({next:r=>this.rows.set(r),error:()=>this.error.set('Chargement impossible.')});}customerName(id:string){return this.customers().find(c=>c.id===id)?.name??'Client';}format(date:string){return new Date(date).toLocaleString('fr-FR',{day:'2-digit',month:'2-digit',hour:'2-digit',minute:'2-digit'});}save(){if(this.form.invalid){this.error.set('Complétez le client et les horaires.');return;}const v=this.form.getRawValue();if(new Date(v.endsAt)<=new Date(v.startsAt)){this.error.set('La fin doit suivre le début.');return;}this.api.createAppointment({...v,startsAt:new Date(v.startsAt).toISOString(),endsAt:new Date(v.endsAt).toISOString()}).subscribe({next:()=>{this.form.reset();this.error.set('');this.reload();},error:()=>this.error.set('Création impossible.')});}}

@Component({standalone:true,imports:[ReactiveFormsModule],template:`<main class="p-4 max-w-3xl mx-auto space-y-5"><div><h1 class="text-2xl font-bold text-ink">Stock</h1><p class="text-sm text-mute">Camion et dépôt</p></div><div class="grid grid-cols-2 gap-3"><button class="secondary" (click)="select('TRUCK')">Camion</button><button class="secondary" (click)="select('DEPOT')">Dépôt</button></div>@if(error()){<p role="alert" class="text-danger text-sm">{{error()}}</p>}<section class="space-y-3">@for(item of rows();track item.id){<div class="panel flex justify-between items-center gap-3"><div><div class="font-semibold">{{item.name}}</div><div class="text-sm text-mute">{{item.quantity}} en stock @if(item.lowStock){· Seuil bas}</div></div><div class="flex gap-2"><button class="min-h-14 min-w-14 rounded-2xl border border-line text-brand font-semibold" (click)="move(item,-1)" aria-label="Retirer une unité de {{item.name}}">−</button><button class="min-h-14 min-w-14 rounded-2xl border border-line text-brand font-semibold" (click)="move(item,1)" aria-label="Ajouter une unité à {{item.name}}">+</button></div></div>}@if(rows().length===0){<p class="panel text-mute">Aucun article dans cet emplacement.</p>}</section><form class="panel space-y-4" [formGroup]="form" (ngSubmit)="save()"><h2 class="text-lg font-semibold">Nouvel article</h2><label class="block text-sm font-semibold">Nom<input class="field mt-2" formControlName="name"></label><label class="block text-sm font-semibold">Référence<input class="field mt-2" formControlName="sku"></label><div class="grid grid-cols-2 gap-3"><label class="block text-sm font-semibold">Quantité<input class="field mt-2" type="number" min="0" formControlName="quantity"></label><label class="block text-sm font-semibold">Seuil bas<input class="field mt-2" type="number" min="0" formControlName="lowStockThreshold"></label></div><button class="primary">Ajouter au {{location()==='TRUCK'?'camion':'dépôt'}}</button></form></main>`})
export class InventoryPage implements OnInit {private api=inject(Api);private fb=inject(FormBuilder);rows=signal<InventoryItem[]>([]);location=signal<'TRUCK'|'DEPOT'>('TRUCK');error=signal('');form=this.fb.nonNullable.group({name:['',Validators.required],sku:[''],quantity:[0,[Validators.required,Validators.min(0)]],lowStockThreshold:[0,[Validators.required,Validators.min(0)]]});ngOnInit(){this.reload();}select(location:'TRUCK'|'DEPOT'){this.location.set(location);this.reload();}reload(){this.api.inventory(this.location()).subscribe({next:r=>this.rows.set(r),error:()=>this.error.set('Chargement impossible.')});}save(){if(this.form.invalid){this.error.set('Vérifiez le nom et les quantités.');return;}this.api.createInventoryItem({...this.form.getRawValue(),location:this.location()}).subscribe({next:()=>{this.form.reset();this.error.set('');this.reload();},error:()=>this.error.set('Création impossible.')});}move(item:InventoryItem,delta:number){this.api.moveInventory(item.id,delta).subscribe({next:()=>{this.error.set('');this.reload();},error:()=>this.error.set('Mouvement impossible : vérifiez la quantité disponible.')});}}
