package br.papito.launcher

import android.service.notification.NotificationListenerService

/**
 * Não faz nada sozinho: o Android exige este serviço (com "Acesso a notificações" liberado)
 * para o launcher poder ler a música que está tocando e mostrar na barra.
 */
class MediaListener : NotificationListenerService()
