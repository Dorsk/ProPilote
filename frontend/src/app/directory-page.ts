import { Component, OnInit, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Artisan, BookingApi, Slot, dayKey, formatTime } from './booking-api';
import { AddressSearch, Address } from './address-search';
import { PublicHeader } from './public-header';
import { ArtisanMap } from './artisan-map';

@Component({standalone:true,imports:[RouterLink,AddressSearch,PublicHeader,ArtisanMap],template:`
<app-public-header />
<main class="mx-auto max-w-6xl space-y-5 p-4 lg:py-8">
  <div><h1 class="text-2xl font-bold text-ink lg:text-3xl">Trouvez un artisan disponible</h1><p class="text-sm text-mute">Choisissez un métier, donnez votre adresse et un jour.</p></div>
  <section class="panel space-y-4">
    <div class="flex flex-wrap gap-2" role="group" aria-label="Métier">@for(t of trades();track t){<button type="button" class="min-h-14 rounded-2xl border px-4 text-sm font-semibold" [class]="trade()===t?'border-brand bg-brand text-white':'border-line bg-card text-ink'" [attr.aria-pressed]="trade()===t" (click)="trade.set(t)">{{t}}</button>}</div>
    <div class="grid gap-3 lg:grid-cols-4 lg:items-start">
      <div class="lg:col-span-2"><app-address-search label="Votre adresse ou votre ville" [value]="address()" (typed)="address.set($event);position.set(null)" (picked)="choose($event)" /></div>
      <label class="block text-sm font-semibold">Jour<input class="field mt-2" type="date" [min]="today" [value]="day()" (change)="day.set($any($event.target).value||today)"></label>
      <label class="block text-sm font-semibold">Moment<select class="field mt-2" (change)="moment.set($any($event.target).value)"><option value="ANY">Peu importe</option><option value="MORNING">Matin</option><option value="AFTERNOON">Après-midi</option></select></label>
    </div>
    @if(error()){<p role="alert" class="text-sm text-danger">{{error()}}</p>}
    <button type="button" class="primary" [disabled]="busy()" (click)="search()">{{busy()?'Recherche…':'Voir les disponibilités'}}</button>
  </section>
  @if(results();as list){
    <p class="text-sm text-mute">{{list.length}} artisan(s) · ceux qui sont libres le jour choisi d’abord, puis par distance</p>
    @if(searched();as center){<app-artisan-map [artisans]="list" [center]="center" />}
    @for(a of list;track a.slug){<article class="panel space-y-3 lg:flex lg:gap-5 lg:space-y-0">
      <div class="space-y-1 lg:w-64 lg:shrink-0"><h2 class="text-lg font-semibold">{{$index+1}}. {{a.name}}</h2><p class="text-sm text-mute">{{a.trades.join(', ')}}</p><p class="text-sm text-mute">{{a.distanceKm}} km@if(a.city){ · {{a.city}}}</p><p class="text-sm">@if(a.reviewCount){Note {{a.rating}}/5 · {{a.reviewCount}} avis}@else{Pas encore d’avis}</p></div>
      <div class="min-w-0 flex-1 overflow-x-auto"><div class="grid min-w-[30rem] grid-cols-6 gap-2">
        @for(d of week(a);track d.key){<div class="space-y-2"><p class="text-center text-xs font-bold" [class.text-brand]="d.key===day()">{{d.label}}</p>@for(s of d.slots;track s.startsAt){<a class="flex min-h-14 items-center justify-center rounded-xl border border-brand text-sm font-semibold text-brand" [routerLink]="['/r',a.slug]" [queryParams]="{creneau:s.startsAt}">{{time(s.startsAt)}}</a>}@empty{<p class="text-center text-mute">–</p>}</div>}
      </div></div>
    </article>}@empty{<p class="panel text-mute">Aucun artisan disponible pour ce métier à cette adresse sur ces dates.</p>}
  }
</main>`})
export class DirectoryPage implements OnInit {
  private api=inject(BookingApi);private route=inject(ActivatedRoute);
  today=dayKey(new Date());trades=signal<string[]>([]);trade=signal(this.route.snapshot.queryParamMap.get('metier')||'Plombier');address=signal('');position=signal<Address|null>(null);searched=signal<Address|null>(null);
  day=signal(this.today);moment=signal('ANY');results=signal<Artisan[]|null>(null);busy=signal(false);error=signal('');
  time=formatTime;
  ngOnInit(){this.api.trades().subscribe({next:t=>this.trades.set(t)});}
  choose(address:Address){this.address.set(address.label);this.position.set(address);}
  search(){
    const position=this.position();
    if(!position){this.error.set('Choisissez votre adresse dans la liste proposée.');return;}
    this.busy.set(true);this.error.set('');
    this.api.search({trade:this.trade(),lat:position.latitude,lon:position.longitude,day:this.day(),moment:this.moment()}).subscribe({
      next:r=>{this.searched.set(position);this.results.set(r);this.busy.set(false);},error:()=>{this.busy.set(false);this.error.set('Recherche impossible. Réessayez.');}});
  }
  week(artisan:Artisan):{key:string;label:string;slots:Slot[]}[]{
    return Array.from({length:6},(_,offset)=>{
      const date=new Date(this.day()+'T12:00:00Z');date.setUTCDate(date.getUTCDate()+offset);const key=date.toISOString().slice(0,10);
      return {key,label:date.toLocaleDateString('fr-FR',{weekday:'short',day:'numeric',timeZone:'UTC'}),slots:artisan.slots.filter(s=>dayKey(s.startsAt)===key).slice(0,4)};
    });
  }
}
