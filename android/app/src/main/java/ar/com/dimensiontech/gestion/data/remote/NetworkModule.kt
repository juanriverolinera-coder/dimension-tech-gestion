package ar.com.dimensiontech.gestion.data.remote

import ar.com.dimensiontech.gestion.BuildConfig
import ar.com.dimensiontech.gestion.data.session.TokenStore
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

object NetworkModule {
    private fun client(tokenStore: TokenStore): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(IdempotencyInterceptor(tokenStore))
        .addInterceptor { chain ->
            val request = chain.request().newBuilder().apply {
                tokenStore.read()?.let { header("Authorization", "Bearer $it") }
            }.build()
            chain.proceed(request)
        }
        .build()

    fun authApi(tokenStore: TokenStore): AuthApi =
        Retrofit.Builder()
            .baseUrl(BuildConfig.API_BASE_URL)
            .client(client(tokenStore))
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AuthApi::class.java)

    fun financeApi(tokenStore: TokenStore): FinanceApi =
        Retrofit.Builder()
            .baseUrl(BuildConfig.API_BASE_URL)
            .client(client(tokenStore))
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(FinanceApi::class.java)

    fun updateApi(tokenStore: TokenStore): AppUpdateApi =
        Retrofit.Builder()
            .baseUrl(BuildConfig.API_BASE_URL)
            .client(client(tokenStore).newBuilder().followRedirects(false).build())
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AppUpdateApi::class.java)

    fun operationsApi(tokenStore: TokenStore): OperationsApi =
        Retrofit.Builder()
            .baseUrl(BuildConfig.API_BASE_URL)
            .client(client(tokenStore))
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(OperationsApi::class.java)
}
