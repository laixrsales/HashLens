package br.ufv.hashlens.di

import br.ufv.hashlens.data.location.AndroidDeviceLocationSource
import br.ufv.hashlens.data.location.DeviceLocationSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Localização do aparelho para a câmera (030 research R2). */
@Module
@InstallIn(SingletonComponent::class)
abstract class LocationModule {
    @Binds
    abstract fun deviceLocationSource(source: AndroidDeviceLocationSource): DeviceLocationSource
}
