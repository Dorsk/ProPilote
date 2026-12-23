import { Component, OnInit, inject, output, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Api } from './api';

@Component({selector:'app-company-profile-form',standalone:true,imports:[ReactiveFormsModule],template:`
<form class="panel space-y-4" [formGroup]="form" (ngSubmit)="save()">
  <div><h2 class="text-lg font-semibold">Mon entreprise</h2><p class="text-sm text-mute">Ces informations apparaissent sur vos devis. Faites vérifier les mentions obligatoires pour votre métier et votre statut.</p></div>
  <label class="block text-sm font-semibold">Nom de l’entreprise<input class="field mt-2" formControlName="name"></label>
  <label class="block text-sm font-semibold">Adresse<input class="field mt-2" formControlName="address"></label>
  <div class="grid grid-cols-2 gap-3"><label class="block text-sm font-semibold">Code postal<input class="field mt-2" formControlName="postcode"></label><label class="block text-sm font-semibold">Ville<input class="field mt-2" formControlName="city"></label></div>
  <label class="block text-sm font-semibold">Téléphone<input class="field mt-2" formControlName="phone"></label>
  <label class="block text-sm font-semibold">E-mail de contact<input class="field mt-2" type="email" formControlName="contactEmail"></label>
  <fieldset class="space-y-4"><legend class="text-sm font-semibold">Copie des devis envoyés par e-mail</legend><p class="text-sm text-mute">Le client voit ces adresses en copie.</p>
    <label class="block text-sm font-semibold">Votre e-mail personnel<input class="field mt-2" type="email" formControlName="ownerEmail"><span class="mt-1 block font-normal text-mute">Laissé vide : l’adresse de votre compte.</span></label>
    <label class="block text-sm font-semibold">E-mail de facturation de l’entreprise<input class="field mt-2" type="email" formControlName="billingEmail"></label>
  </fieldset>
  <label class="block text-sm font-semibold">SIRET (14 chiffres)<input class="field mt-2" inputmode="numeric" formControlName="siret"></label>
  <label class="block text-sm font-semibold">N° de TVA intracommunautaire<input class="field mt-2" formControlName="vatNumber"></label>
  <label class="block text-sm font-semibold">Forme juridique, capital, RCS ou répertoire des métiers<input class="field mt-2" formControlName="legalInfo"></label>
  <label class="block text-sm font-semibold">Assurance (assureur, contrat, zone couverte)<textarea class="field mt-2 py-4" rows="3" formControlName="insuranceInfo"></textarea></label>
  <label class="block text-sm font-semibold">Conditions de paiement<textarea class="field mt-2 py-4" rows="3" formControlName="paymentTerms"></textarea></label>
  <label class="block text-sm font-semibold">Validité d’un devis (jours)<input class="field mt-2" type="number" min="1" max="365" formControlName="quoteValidityDays"></label>
  <label class="flex items-center gap-3 min-h-14 text-sm"><input type="checkbox" formControlName="vatExempt">Franchise en base de TVA (article 293 B)</label>
  @if(error()){<p role="alert" class="text-sm text-danger">{{error()}}</p>}
  @if(success()){<p role="status" class="text-sm text-ink">{{success()}}</p>}
  <button class="primary" [disabled]="!loaded()">Enregistrer les informations</button>
</form>`})
export class CompanyProfileForm implements OnInit {
  private api=inject(Api);private fb=inject(FormBuilder);
  saved=output<void>();loaded=signal(false);error=signal('');success=signal('');
  form=this.fb.nonNullable.group({name:['',Validators.required],address:[''],postcode:[''],city:[''],phone:[''],contactEmail:['',Validators.email],siret:['',Validators.pattern(/^(\s*\d){14}\s*$/)],vatNumber:[''],legalInfo:[''],insuranceInfo:[''],paymentTerms:[''],quoteValidityDays:[30,[Validators.required,Validators.min(1),Validators.max(365)]],vatExempt:[false],ownerEmail:['',Validators.email],billingEmail:['',Validators.email]});
  ngOnInit(){this.api.companyProfile().subscribe({next:p=>{this.form.patchValue(Object.fromEntries(Object.entries(p).map(([k,v])=>[k,v??''])));this.loaded.set(true);},error:()=>this.error.set('Impossible de charger les informations.')});}
  save(){
    this.success.set('');
    if(this.form.invalid){this.error.set('Vérifiez le nom, l’e-mail, le SIRET et la durée de validité.');return;}
    this.error.set('');
    this.api.saveCompanyProfile(this.form.getRawValue()).subscribe({next:()=>{this.success.set('Informations enregistrées.');this.saved.emit();},error:()=>this.error.set('Enregistrement impossible.')});
  }
}
