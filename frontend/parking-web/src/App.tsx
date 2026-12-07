import { Navigate, Outlet, Route, Routes } from 'react-router-dom'
import { LoginPage } from './auth/LoginPage'
import { RegisterPage } from './auth/RegisterPage'
import { RequireAuth } from './auth/RequireAuth'
import { HOME_PATH } from './auth/safeNext'
import { AppLayout } from './layout/AppLayout'
import { NewParkingPage } from './parking/NewParkingPage'
import { PaymentResultPage } from './payment/PaymentResultPage'
import { ActiveSessionsPage } from './sessions/ActiveSessionsPage'
import { HistoryPage } from './sessions/HistoryPage'
import { VehiclesPage } from './vehicles/VehiclesPage'
import { ZonesPage } from './zones/ZonesPage'

export default function App() {
  return (
    <Routes>
      <Route element={<AppLayout />}>
        {/* Public: login, registration and zones (zones can be viewed before registering). */}
        <Route path="/login" element={<LoginPage />} />
        <Route path="/register" element={<RegisterPage />} />
        <Route path="/zones" element={<ZonesPage />} />
        <Route element={<RequireAuth><Outlet /></RequireAuth>}>
          <Route path="/vehicles" element={<VehiclesPage />} />
          <Route path="/park/:zoneId" element={<NewParkingPage />} />
          <Route path="/sessions" element={<ActiveSessionsPage />} />
          <Route path="/history" element={<HistoryPage />} />
          <Route path="/payment/:result" element={<PaymentResultPage />} />
        </Route>
      </Route>
      {/* Zones are the first page ("/") and the fallback for unknown addresses. */}
      <Route path="*" element={<Navigate to={HOME_PATH} replace />} />
    </Routes>
  )
}
