import { Outlet, Route, Routes } from 'react-router-dom'
import { ChangePasswordPage } from './auth/ChangePasswordPage'
import { RedirectHome, RequireRole, RequireStep } from './auth/guards'
import { LoginPage } from './auth/LoginPage'
import { MfaCodePage } from './auth/MfaCodePage'
import { MfaSetupPage } from './auth/MfaSetupPage'
import { MerchantDetailPage } from './admin/MerchantDetailPage'
import { MerchantsPage } from './admin/MerchantsPage'
import { PaymentMethodsPage } from './admin/PaymentMethodsPage'
import { AppLayout } from './layout/AppLayout'
import { PlaceholderPage } from './layout/PlaceholderPage'

export default function App() {
  return (
    <Routes>
      <Route element={<AppLayout />}>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/password" element={<RequireStep scope="PASSWORD_CHANGE"><ChangePasswordPage /></RequireStep>} />
        <Route path="/mfa/setup" element={<RequireStep scope="MFA_SETUP"><MfaSetupPage /></RequireStep>} />
        <Route path="/mfa" element={<RequireStep scope="MFA_PENDING"><MfaCodePage /></RequireStep>} />
        <Route path="/admin" element={<RequireRole role="SUPER_ADMIN"><Outlet /></RequireRole>}>
          <Route path="merchants" element={<MerchantsPage />} />
          <Route path="merchants/:id" element={<MerchantDetailPage />} />
          <Route path="payment-methods" element={<PaymentMethodsPage />} />
          <Route path="plugins" element={<PlaceholderPage title="Plug-inovi" />} />
          <Route path="audit-log" element={<PlaceholderPage title="Audit log" />} />
        </Route>
        <Route path="/merchant" element={<RequireRole role="MERCHANT_ADMIN"><Outlet /></RequireRole>}>
          <Route path="methods" element={<PlaceholderPage title="Metode plaćanja" />} />
          <Route path="settings" element={<PlaceholderPage title="Podešavanja" />} />
          <Route path="api-key" element={<PlaceholderPage title="API ključ" />} />
        </Route>
      </Route>
      <Route path="*" element={<RedirectHome />} />
    </Routes>
  )
}
