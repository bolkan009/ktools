package dev.ktools.archivos;

import android.os.Bundle;
import android.os.ParcelFileDescriptor;

/** Lo que se le puede pedir a ServicioPrivado, que corre con los permisos que presta Shizuku. */
interface IPrivado {
    Bundle dato(String ruta) = 1;
    /** Por trozos: una carpeta con miles de archivos no cabe en un solo mensaje. */
    Bundle listar(String ruta, int desde) = 2;
    ParcelFileDescriptor abrir(String ruta, String modo) = 3;
    boolean crear(String ruta, boolean carpeta) = 4;
    boolean renombrar(String ruta, String otra) = 5;
    boolean borrar(String ruta) = 6;

    /** Shizuku lo llama con este número para cerrar el proceso. */
    void destroy() = 16777114;
}
