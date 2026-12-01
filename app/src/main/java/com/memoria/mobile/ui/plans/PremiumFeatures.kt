package com.memoria.mobile.ui.plans

import androidx.annotation.DrawableRes
import com.memoria.mobile.R

/** One line of the Premium list: its icon, the title in bold, then the description. */
data class PremiumBenefit(
    val title: String,
    val description: String,
    @DrawableRes val iconRes: Int,
    val isNew: Boolean = false,
)

/**
 * What Premium unlocks, in the order and with the text of the web page's `premium-benefits` list.
 * The icons are the 12 "Ícones das funcionalidades", numbered 1 to 12 in this same order.
 */
val PREMIUM_FEATURES = listOf(
    PremiumBenefit("Cadastro ilimitado de medicações", "Cadastre quantos remédios precisar, com dose, horário e foto. Sem limite.", R.drawable.plan_benefit_medicacoes),
    PremiumBenefit("Relatórios avançados", "Veja sua adesão ao tratamento em gráficos e leve um resumo nas consultas.", R.drawable.plan_benefit_relatorios),
    PremiumBenefit("Múltiplos contatos de emergência", "Cadastre filhos, cuidadores e vizinhos para serem avisados se algo faltar.", R.drawable.plan_benefit_contatos),
    PremiumBenefit("Alertas aos contatos via WhatsApp e e-mail", "Se uma dose for esquecida, seus contatos recebem o aviso automaticamente.", R.drawable.plan_benefit_alertas),
    PremiumBenefit("Receitas guardadas por foto no histórico", "Fotografe a receita e consulte quando quiser, na farmácia ou no consultório.", R.drawable.plan_benefit_receitas),
    PremiumBenefit("Interação medicamentosa", "Saiba se dois remédios podem ser tomados juntos antes de misturar.", R.drawable.plan_benefit_interacao, isNew = true),
    PremiumBenefit("Verificadores de segurança", "Interação entre remédios, perda de nutrientes e outros alertas de proteção.", R.drawable.plan_benefit_seguranca, isNew = true),
    PremiumBenefit("Assistente de IA", "Tire dúvidas sobre remédios e horários conversando em linguagem simples.", R.drawable.plan_benefit_assistente, isNew = true),
    PremiumBenefit("Agendamento de consultas médicas", "Marque e acompanhe suas consultas no app, com lembrete antes da data.", R.drawable.plan_benefit_agendamento),
    PremiumBenefit("Sem anúncios", "Nenhum anúncio interrompendo. Só o que importa: seus remédios.", R.drawable.plan_benefit_sem_anuncios),
    PremiumBenefit("Histórico de consultas", "Todas as visitas médicas reunidas, prontas para a próxima consulta.", R.drawable.plan_benefit_historico),
    PremiumBenefit("Reposição automática de estoque", "Acompanha seu estoque e avisa a farmácia escolhida quando está na hora de repor.", R.drawable.plan_benefit_reposicao),
)
