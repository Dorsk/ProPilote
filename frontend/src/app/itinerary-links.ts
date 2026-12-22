import { Component, computed, input } from '@angular/core';

/** Liens vers Waze et Google Maps : aucun compte à connecter. */
@Component({selector:'app-itinerary-links',standalone:true,template:`
<div class="grid grid-cols-2 gap-3">
  <a class="primary flex items-center justify-center" [href]="waze()" target="_blank" rel="noopener noreferrer">Waze</a>
  <a class="primary flex items-center justify-center" [href]="maps()" target="_blank" rel="noopener noreferrer">Google Maps</a>
</div>`})
export class ItineraryLinks {
  address=input.required<string>();
  waze=computed(()=>'https://waze.com/ul?navigate=yes&q='+encodeURIComponent(this.address()));
  maps=computed(()=>'https://www.google.com/maps/dir/?api=1&destination='+encodeURIComponent(this.address()));
}
