// Les notifications arrivent sans contenu : aucune donnée de client ne transite par le relais du navigateur.
self.addEventListener('push', (event) => {
  event.waitUntil(self.registration.showNotification('ProPilote', {
    body: 'Du nouveau dans vos demandes de rendez-vous.',
    icon: '/icon-192.png',
    tag: 'bookings',
  }));
});
self.addEventListener('notificationclick', (event) => {
  event.notification.close();
  event.waitUntil(self.clients.openWindow('/bookings'));
});
